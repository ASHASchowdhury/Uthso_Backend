"""Utsho CUP tissue-of-origin service.

Run:  uvicorn app.main:app --port 8000
Env:  CUP_ARTIFACT_DIR (default artifacts/demo), CUP_DB (default data/cup.db), CUP_CORS (comma list)
"""
from __future__ import annotations

import json
import logging
import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, HTTPException, Query, Request
from fastapi.exceptions import RequestValidationError
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

from . import artifact as artifact_mod
from . import encoders
from .model import InputProblem, Predictor
from .schemas import Stage1Request, Stage2Request
from .store import Store

ROOT = Path(__file__).resolve().parent.parent
log = logging.getLogger("utsho.cup")
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")

DISCLAIMER = (
    "Decision support only, not a diagnosis. The 90% coverage is an average over past cases "
    "and may be lower at a new hospital."
)


class ModelUnavailable(Exception):
    def __init__(self, code: str, message: str):
        self.code, self.message = code, message


class State:
    predictor: Predictor | None = None
    error: ModelUnavailable | None = None
    store: Store | None = None


state = State()


def load_model() -> None:
    path = os.environ.get("CUP_ARTIFACT_DIR", str(ROOT / "artifacts" / "demo"))
    try:
        art = artifact_mod.load(path)
        enc = encoders.build(art.encoder)
        state.predictor, state.error = Predictor(art, enc), None
        log.info("Loaded CUP model %s (%s)%s", art.version, art.fingerprint, " [DEMO]" if art.demo else "")
    except (artifact_mod.ArtifactError, encoders.EncoderError) as exc:
        state.predictor, state.error = None, ModelUnavailable(exc.code, exc.message)
        log.error("CUP model not loaded: %s", exc.message)


@asynccontextmanager
async def lifespan(_: FastAPI):
    state.store = Store(os.environ.get("CUP_DB", str(ROOT / "data" / "cup.db")))
    load_model()
    yield


app = FastAPI(title="Utsho CUP service", version="1.0.0", lifespan=lifespan)
app.add_middleware(
    CORSMiddleware,
    allow_origins=os.environ.get("CUP_CORS", "http://localhost:5173").split(","),
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)


# ---------- errors: one shape everywhere {code, message, errors?} ----------
@app.exception_handler(InputProblem)
async def _input(_: Request, exc: InputProblem):
    n = len(exc.errors)
    return JSONResponse(status_code=422, content={
        "code": "invalid_input", "message": f"{n} input{'s' if n > 1 else ''} need attention", "errors": exc.errors,
    })


@app.exception_handler(RequestValidationError)
async def _validation(_: Request, exc: RequestValidationError):
    errors = {".".join(str(p) for p in e["loc"] if p != "body"): e["msg"] for e in exc.errors()}
    return JSONResponse(status_code=422, content={
        "code": "invalid_input", "message": f"{len(errors)} input(s) need attention", "errors": errors,
    })


@app.exception_handler(ModelUnavailable)
async def _unavailable(_: Request, exc: ModelUnavailable):
    return JSONResponse(status_code=503, content={"code": exc.code, "message": exc.message})


@app.exception_handler(encoders.EncoderError)
async def _encoder(_: Request, exc: encoders.EncoderError):
    return JSONResponse(status_code=503, content={"code": exc.code, "message": exc.message})


def predictor() -> Predictor:
    if state.predictor is None:
        raise state.error or ModelUnavailable("model_not_loaded", "The CUP model is not loaded.")
    return state.predictor


def public(result: dict | None) -> dict | None:
    if result is None:
        return None
    return {k: v for k, v in result.items() if not k.startswith("_")}


def model_block(version: str) -> dict:
    p = state.predictor
    return {"version": version, "demo": bool(p and p.art.demo), "current": bool(p and version == model_tag(p))}


def model_tag(p: Predictor) -> str:
    return f"{p.art.version}+{p.art.fingerprint}"


def case_view(row: dict) -> dict:
    s1 = json.loads(row["stage1_result"])
    s2 = json.loads(row["stage2_result"]) if row["stage2_result"] else None
    return {
        "case_id": row["id"],
        "patient_id": row["patient_id"],
        "stage": row["stage"],
        "created_at": row["created_at"],
        "updated_at": row["updated_at"],
        "stage1": {**public(s1), "model": model_block(row["stage1_model"])},
        "stage2": {**public(s2), "model": model_block(row["stage2_model"])} if s2 else None,
        "stage1_input": json.loads(row["stage1_input"]),
        "stage2_input": json.loads(row["stage2_input"]) if row["stage2_input"] else None,
        "disclaimer": DISCLAIMER,
    }


# ---------- routes ----------
@app.get("/health")
def health():
    if state.predictor:
        return {"status": "ready", "model": model_tag(state.predictor), "demo": state.predictor.art.demo}
    err = state.error
    return JSONResponse(status_code=503, content={
        "status": "model_unavailable", "code": err.code if err else "model_not_loaded",
        "message": err.message if err else "Not loaded yet.",
    })


@app.get("/model")
def model_info():
    p = predictor()
    return {**p.art.describe(), "tag": model_tag(p), "disclaimer": DISCLAIMER}


@app.post("/predict/stage1", status_code=201)
def predict_stage1(req: Stage1Request):
    p = predictor()
    result = p.stage1(req)
    payload = req.model_dump()
    case_id = state.store.create(req.patient_id, payload, result, model_tag(p))
    log.info("stage1 case=%s patient=%s top1=%s set=%s rec=%s", case_id, req.patient_id,
             result["top3"][0]["site"], result["prediction_set"]["sites"], result["recommendation"]["code"])
    return case_view(state.store.get(case_id))


@app.post("/predict/stage2")
def predict_stage2(req: Stage2Request):
    p = predictor()
    row = state.store.get(req.case_id)
    if not row:
        raise HTTPException(404, detail={"code": "case_not_found", "message": f"No case {req.case_id}."})
    stage1 = json.loads(row["stage1_result"])
    result = p.stage2(stage1, req.ngs)
    if row["stage1_model"] != model_tag(p):
        result["warnings"].append(
            "Stage 1 was scored with an older model version. The update uses its stored probabilities."
        )
    state.store.add_stage2(req.case_id, req.model_dump(), result, model_tag(p))
    c = result["comparison"]
    log.info("stage2 case=%s top1 %s->%s set %s->%s", req.case_id, c["stage1_top1"], c["stage2_top1"],
             c["set_before"], c["set_after"])
    return case_view(state.store.get(req.case_id))


@app.get("/cases")
def list_cases(patient_id: str | None = Query(None), limit: int = Query(50, ge=1, le=200)):
    rows = state.store.for_patient(patient_id) if patient_id else state.store.recent(limit)
    return [case_view(r) for r in rows]


@app.get("/cases/{case_id}")
def get_case(case_id: str):
    row = state.store.get(case_id)
    if not row:
        raise HTTPException(404, detail={"code": "case_not_found", "message": f"No case {case_id}."})
    return case_view(row)


@app.exception_handler(HTTPException)
async def _http(_: Request, exc: HTTPException):
    body = exc.detail if isinstance(exc.detail, dict) else {"code": "error", "message": str(exc.detail)}
    return JSONResponse(status_code=exc.status_code, content=body)

# Contract used by the Spring backend (HttpInferenceClient -> POST /v1/predict).
from .backend_api import mount as _mount_v1  # noqa: E402

_mount_v1(app, predictor, model_tag)
