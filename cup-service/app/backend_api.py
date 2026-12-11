"""POST /v1/predict: the contract the Spring backend's HttpInferenceClient calls.

The backend owns cases, input versions, sign-off and audit. This route is stateless: it maps the
backend's coded inputs onto the model's vocabulary, runs Stage 1 (and the Stage 2 Bayesian update
when stage == 2) and answers in the backend's snake_case shape. Site keys are the backend's
CancerSite names (LUNG, PANCREATOBILIARY, ...).
"""
from __future__ import annotations

import logging
import re
import time
from typing import Literal, Optional

from fastapi import APIRouter
from pydantic import BaseModel, Field, field_validator

from .schemas import GeneCall, NgsInput, Stage1Request

log = logging.getLogger("cup.v1")
router = APIRouter()


class PredictRequest(BaseModel):
    stage: Literal[1, 2]
    sex: Optional[str] = None
    age: Optional[int] = Field(None, ge=0, le=120)
    text: Optional[str] = Field(None, max_length=40000)
    ihc: dict[str, str] = Field(default_factory=dict, description="marker -> POS | NEG")
    genes: list[str] = Field(default_factory=list, description="altered genes")
    cnvs: list[str] = Field(default_factory=list)
    fusions: list[str] = Field(default_factory=list)
    tmb: Optional[float] = Field(None, ge=0, le=500)
    msi: Optional[str] = None
    signatures: list[str] = Field(default_factory=list)
    allowed_sites: Optional[list[str]] = None
    tested_genes: Optional[list[str]] = Field(None, description="genes on the panel; null = panel not recorded")
    panel_mb: Optional[float] = Field(None, gt=0, le=60)

    # Jackson writes empty Java lists/maps as null; read null as "none recorded".
    @field_validator("ihc", mode="before")
    @classmethod
    def _null_map(cls, v):
        return {} if v is None else v

    @field_validator("genes", "cnvs", "fusions", "signatures", mode="before")
    @classmethod
    def _null_list(cls, v):
        return [] if v is None else v


def key(s: str) -> str:
    return re.sub(r"[^A-Z0-9]+", "_", s.upper()).strip("_")


def squash(s: str) -> str:
    return key(s).replace("_", "")


def site_key(model_site: str) -> str:
    return key(model_site)


def lookup(name: str, vocab: list[str]) -> str | None:
    """'TTF-1' -> 'TTF1', 'Melan-A' -> 'MELAN_A', 'ERBB2 amp' -> 'ERBB2', 'ALK fusion' -> 'ALK'."""
    by_squash = {squash(v): v for v in vocab}
    for cand in (name, re.sub(r"\s+(amp|del|fusion|loss|gain|mut)$", "", name.strip(), flags=re.I),
                 name.split("-")[0]):
        hit = by_squash.get(squash(cand))
        if hit:
            return hit
    return None


def build(req: PredictRequest, markers: list[str], genes: list[str]) -> tuple[Stage1Request, NgsInput | None, list[str]]:
    notes: list[str] = []
    ihc: dict[str, str] = {}
    for m, v in req.ihc.items():
        mk = lookup(m, markers)
        val = {"POS": "positive", "NEG": "negative", "EQUIVOCAL": "equivocal"}.get(v.upper())
        if mk and val:
            ihc[mk] = val
        elif val:
            notes.append(f"IHC {m} is not used by this model.")
    s1 = Stage1Request(pathology_report=req.text if req.text and req.text.strip() else None, ihc=ihc)
    if req.stage == 1:
        return s1, None, notes

    altered = {g for g in (lookup(x, genes) for x in [*req.genes, *req.cnvs, *req.fusions]) if g}
    tested = set(altered)
    if req.tested_genes is not None:
        tested |= {g for g in (lookup(x, genes) for x in req.tested_genes) if g}
    calls = {g: GeneCall(tested=True, status="altered" if g in altered else "not_altered") for g in sorted(tested)}
    msi = {"MSI_H": "MSI-H", "MSI-H": "MSI-H", "MSS": "MSS"}.get((req.msi or "").upper())
    ngs = NgsInput(genes=calls, panel_size_mb=req.panel_mb, tmb=req.tmb, msi=msi)
    return s1, ngs, notes


def probs(result: dict, sites: list[str]) -> dict[str, float]:
    """Unrounded, so the backend's renormalisation and ranking see the model's real numbers."""
    return {site_key(s): float(v) for s, v in zip(sites, result["_p"])}


def mount(app, predictor, model_tag) -> None:
    @router.post("/v1/predict")
    def predict(req: PredictRequest):
        started = time.perf_counter()
        p = predictor()
        s1_req, ngs, notes = build(req, p.art.ihc_markers, p.art.genes)
        s1 = p.stage1(s1_req)
        final = p.stage2(s1, ngs) if ngs is not None else s1
        allowed = {key(s) for s in req.allowed_sites} if req.allowed_sites else None
        site_set = [site_key(s) for s in final["prediction_set"]["sites"]]
        if allowed is not None:
            site_set = [s for s in site_set if s in allowed]
        out = {
            "model_version": model_tag(p),
            "probabilities": probs(final, p.art.sites),
            "model1": {"probabilities": probs(s1, p.art.sites), "weight": 1.0 if ngs is None else 0.0},
            "model2": {"probabilities": probs(final, p.art.sites), "weight": 1.0} if ngs is not None else None,
            "site_set": site_set,
            "demo": p.art.demo,
            "latency_ms": int((time.perf_counter() - started) * 1000),
            "recommendation": final["recommendation"]["code"],
            "ngs_change_chance": s1["ngs_change_chance"] if ngs is None else None,
            "warnings": [*final["warnings"], *notes],
        }
        log.info("v1 stage=%s top=%s set=%s rec=%s", req.stage, final["top3"][0]["site"], site_set, out["recommendation"])
        return out

    app.include_router(router)
