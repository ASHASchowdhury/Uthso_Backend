"""Loads and validates a versioned CUP model artifact directory.

Layout (format "utsho-cup-linear-v1"):
    manifest.json   sites, markers, gene universe, encoder, per-stage calibration
    stage1.npz      W (n_sites x n_features), b (n_sites)
    stage2.npz      gene_rate (n_genes x n_sites), msi_rate, tmb_logmean, tmb_logsd (n_sites each)
    change.npz      w (n_change_features), b
"""
from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass
from pathlib import Path

import numpy as np

FORMAT = "utsho-cup-linear-v1"
CHANGE_FEATURES = 6  # see model.change_features


class ArtifactError(Exception):
    """The artifact is missing, incomplete or inconsistent."""

    def __init__(self, code: str, message: str):
        super().__init__(message)
        self.code = code
        self.message = message


@dataclass(frozen=True)
class StageCalibration:
    temperature: float
    qhat: float
    target_coverage: float


@dataclass(frozen=True)
class Artifact:
    path: Path
    version: str
    fingerprint: str
    demo: bool
    sites: list[str]
    ihc_markers: list[str]
    genes: list[str]
    text_fields: list[str]
    encoder: dict
    stage1: StageCalibration
    stage2: StageCalibration
    change_threshold: float
    W1: np.ndarray
    b1: np.ndarray
    gene_rate: np.ndarray
    msi_rate: np.ndarray
    tmb_logmean: np.ndarray
    tmb_logsd: np.ndarray
    change_w: np.ndarray
    change_b: float
    metrics: dict

    @property
    def text_dim(self) -> int:
        return int(self.encoder["dim"])

    @property
    def n_features(self) -> int:
        return len(self.text_fields) * (self.text_dim + 1) + 2 * len(self.ihc_markers)

    def describe(self) -> dict:
        return {
            "version": self.version,
            "fingerprint": self.fingerprint,
            "demo": self.demo,
            "sites": self.sites,
            "ihc_markers": self.ihc_markers,
            "genes": self.genes,
            "text_fields": self.text_fields,
            "encoder": self.encoder["type"],
            "stage1": {"temperature": self.stage1.temperature, "target_coverage": self.stage1.target_coverage},
            "stage2": {"temperature": self.stage2.temperature, "target_coverage": self.stage2.target_coverage},
            "change_threshold": self.change_threshold,
            "metrics": self.metrics,
        }


def _need(path: Path, name: str) -> Path:
    p = path / name
    if not p.is_file():
        raise ArtifactError("model_file_missing", f"Model file '{name}' is missing from {path}.")
    return p


def _calibration(manifest: dict, stage: str) -> StageCalibration:
    block = manifest.get(stage) or {}
    try:
        t = float(block["temperature"])
        q = float(block["conformal_qhat"])
        cov = float(block.get("target_coverage", 0.9))
    except (KeyError, TypeError, ValueError) as exc:
        raise ArtifactError("artifact_invalid", f"manifest.{stage} needs temperature and conformal_qhat.") from exc
    if t <= 0 or not 0 < q <= 1:
        raise ArtifactError("artifact_invalid", f"manifest.{stage} has an out-of-range temperature or threshold.")
    return StageCalibration(t, q, cov)


def load(path: str | Path) -> Artifact:
    path = Path(path)
    if not path.is_dir():
        raise ArtifactError("model_file_missing", f"Model folder {path} does not exist. Set CUP_ARTIFACT_DIR.")

    manifest_path = _need(path, "manifest.json")
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        raise ArtifactError("artifact_invalid", f"manifest.json is not valid JSON: {exc}") from exc
    if manifest.get("format") != FORMAT:
        raise ArtifactError("artifact_invalid", f"Expected format '{FORMAT}', got '{manifest.get('format')}'.")

    files = {"stage1": "stage1.npz", "stage2": "stage2.npz", "change": "change.npz"}
    paths = {k: _need(path, v) for k, v in files.items()}

    digest = hashlib.sha256(manifest_path.read_bytes())
    for k in sorted(paths):
        digest.update(paths[k].read_bytes())

    s1, s2, ch = (np.load(paths[k]) for k in ("stage1", "stage2", "change"))
    sites, markers, genes = manifest["sites"], manifest["ihc_markers"], manifest["gene_universe"]
    encoder = manifest["text_encoder"]

    art = Artifact(
        path=path,
        version=str(manifest["version"]),
        fingerprint=digest.hexdigest()[:12],
        demo=bool(manifest.get("demo", False)),
        sites=list(sites),
        ihc_markers=list(markers),
        genes=list(genes),
        text_fields=list(manifest.get("text_fields", ["clinical_notes", "pathology_report", "pet_ct_report"])),
        encoder=encoder,
        stage1=_calibration(manifest, "stage1"),
        stage2=_calibration(manifest, "stage2"),
        change_threshold=float(manifest["change_predictor"]["threshold"]),
        W1=s1["W"], b1=s1["b"],
        gene_rate=s2["gene_rate"], msi_rate=s2["msi_rate"],
        tmb_logmean=s2["tmb_logmean"], tmb_logsd=s2["tmb_logsd"],
        change_w=ch["w"], change_b=float(ch["b"]),
        metrics=manifest.get("metrics", {}),
    )

    n = len(sites)
    checks = [
        (art.W1.shape == (n, art.n_features), f"stage1 W should be {(n, art.n_features)}, is {art.W1.shape}"),
        (art.b1.shape == (n,), "stage1 b has the wrong length"),
        (art.gene_rate.shape == (len(genes), n), f"stage2 gene_rate should be {(len(genes), n)}"),
        (art.msi_rate.shape == (n,) and art.tmb_logmean.shape == (n,) and art.tmb_logsd.shape == (n,),
         "stage2 msi/tmb arrays have the wrong length"),
        (art.change_w.shape == (CHANGE_FEATURES,), f"change predictor needs {CHANGE_FEATURES} weights"),
        (bool(np.all((art.gene_rate > 0) & (art.gene_rate < 1))), "gene_rate must be strictly between 0 and 1"),
    ]
    for ok, msg in checks:
        if not ok:
            raise ArtifactError("artifact_invalid", msg)
    return art
