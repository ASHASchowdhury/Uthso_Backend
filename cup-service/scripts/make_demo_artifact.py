"""Build a DEMO artifact so the service and UI can run before the trained Colab model is exported.

It is NOT the trained pipeline. It is a naive-Bayes model built from rough textbook marker and
mutation frequencies, then calibrated (temperature + split conformal, per stage) and given a
change predictor on synthetic cases drawn from the same tables. Every response it produces is
flagged demo=true and the UI says so.

    python scripts/make_demo_artifact.py [out_dir]
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from app import artifact as artifact_mod  # noqa: E402
from app import encoders  # noqa: E402
from app.encoders import bucket  # noqa: E402
from app.model import Predictor, conformal_set, softmax  # noqa: E402
from app.schemas import GeneCall, NgsInput, Stage1Request  # noqa: E402

SITES = ["Lung", "Breast", "Colorectal", "Pancreatobiliary", "Ovary", "Prostate", "Kidney", "Melanoma"]
PRIOR = np.array([.26, .10, .13, .20, .08, .07, .07, .09])
TEXT_FIELDS = ["clinical_notes", "pathology_report", "pet_ct_report"]
DIM = 4096
TARGET = 0.90

#            Lung Brst  CRC  Panc  Ovry Prst  Kidn Mela
IHC = {
    "CK7":         [.90, .88, .10, .75, .90, .10, .20, .03],
    "CK20":        [.08, .05, .85, .40, .10, .08, .05, .03],
    "TTF1":        [.75, .03, .03, .03, .03, .03, .03, .02],
    "NAPSIN_A":    [.70, .03, .03, .04, .08, .02, .30, .02],
    "CDX2":        [.05, .03, .90, .30, .08, .03, .03, .02],
    "SATB2":       [.04, .03, .85, .10, .05, .04, .03, .03],
    "GATA3":       [.05, .90, .05, .10, .08, .05, .05, .03],
    "ER":          [.06, .80, .05, .05, .65, .05, .05, .03],
    "PR":          [.04, .60, .04, .04, .35, .04, .04, .03],
    "MAMMAGLOBIN": [.05, .60, .04, .05, .10, .03, .03, .03],
    "PAX8":        [.04, .04, .04, .08, .90, .04, .85, .03],
    "WT1":         [.04, .04, .04, .04, .80, .04, .08, .10],
    "PSA":         [.02, .03, .02, .02, .02, .92, .02, .02],
    "NKX3_1":      [.02, .05, .02, .02, .02, .95, .02, .02],
    "SOX10":       [.03, .06, .03, .03, .03, .03, .03, .95],
    "MELAN_A":     [.02, .02, .02, .02, .03, .02, .05, .85],
    "SMAD4":       [.97, .97, .85, .45, .97, .97, .97, .97],  # positive = retained; loss suggests pancreas
}
KEYWORDS = {
    "adenocarcinoma":              [.80, .60, .90, .90, .40, .85, .20, .02],
    "smoker":                      [.60, .15, .20, .25, .10, .20, .30, .15],
    "mediastinal lymphadenopathy": [.50, .15, .05, .05, .05, .05, .10, .10],
    "pleural effusion":            [.35, .20, .05, .05, .15, .02, .05, .05],
    "axillary":                    [.05, .60, .02, .02, .02, .02, .02, .10],
    "liver metastases":            [.30, .25, .60, .60, .15, .05, .20, .30],
    "peritoneal":                  [.05, .10, .30, .35, .70, .02, .03, .05],
    "ascites":                     [.05, .05, .20, .30, .65, .02, .02, .03],
    "osteoblastic":                [.05, .15, .02, .02, .01, .80, .02, .02],
    "bone":                        [.35, .40, .08, .08, .05, .85, .30, .15],
    "cea":                         [.20, .15, .70, .40, .15, .05, .05, .05],
    "ca-125":                      [.10, .15, .15, .20, .85, .05, .05, .05],
    "ca19-9":                      [.10, .05, .30, .75, .15, .02, .02, .02],
    "jaundice":                    [.02, .02, .05, .45, .02, .02, .02, .02],
    "weight loss":                 [.40, .20, .40, .60, .30, .30, .40, .20],
    "hematuria":                   [.02, .02, .02, .02, .02, .10, .55, .02],
    "clear cell":                  [.03, .02, .02, .02, .15, .02, .80, .02],
    "serous":                      [.02, .02, .02, .02, .75, .02, .02, .02],
    "mucinous":                    [.05, .08, .45, .30, .25, .02, .02, .02],
    "pigment":                     [.01, .01, .01, .01, .01, .01, .01, .50],
    "spindle":                     [.05, .05, .02, .02, .02, .02, .15, .40],
    "brain":                       [.25, .15, .03, .03, .02, .02, .08, .35],
    "adrenal":                     [.30, .05, .05, .05, .03, .02, .20, .15],
    "lytic":                       [.15, .15, .05, .05, .02, .05, .50, .10],
    "psa":                         [.02, .02, .02, .02, .02, .85, .02, .02],
    "subcutaneous nodules":        [.05, .05, .02, .02, .02, .02, .05, .45],
}
GENES = {
    "KRAS":   [.30, .03, .45, .90, .10, .02, .02, .02],
    "EGFR":   [.15, .02, .02, .02, .02, .02, .02, .02],
    "ALK":    [.05, .01, .01, .01, .01, .01, .01, .01],
    "BRAF":   [.04, .02, .10, .03, .05, .02, .02, .50],
    "NRAS":   [.02, .02, .05, .02, .02, .02, .02, .25],
    "TP53":   [.65, .40, .60, .70, .90, .30, .05, .15],
    "PIK3CA": [.08, .40, .18, .05, .10, .05, .03, .03],
    "ERBB2":  [.03, .15, .05, .05, .03, .02, .02, .02],
    "APC":    [.04, .03, .80, .05, .03, .03, .02, .04],
    "SMAD4":  [.04, .02, .15, .40, .02, .02, .02, .02],
    "CDKN2A": [.25, .05, .03, .60, .05, .03, .10, .45],
    "BRCA1":  [.02, .08, .02, .03, .15, .03, .02, .02],
    "BRCA2":  [.03, .08, .03, .06, .08, .10, .02, .03],
    "VHL":    [.01, .01, .01, .01, .01, .01, .75, .01],
    "PBRM1":  [.02, .02, .02, .02, .02, .02, .40, .02],
    "KIT":    [.02, .01, .01, .01, .01, .01, .01, .05],
    "AR":     [.02, .03, .02, .02, .02, .15, .02, .02],
    "SPOP":   [.01, .02, .01, .01, .01, .10, .01, .01],
    "ESR1":   [.01, .10, .01, .01, .03, .01, .01, .01],
    "STK11":  [.15, .02, .02, .04, .02, .02, .02, .02],
    "KEAP1":  [.15, .02, .02, .02, .02, .02, .02, .02],
    "ARID1A": [.07, .06, .12, .08, .25, .03, .05, .05],
    "PTEN":   [.05, .06, .04, .02, .05, .20, .03, .10],
    "MLH1":   [.01, .01, .08, .01, .03, .01, .01, .01],
}
MSI = np.array([.01, .01, .12, .02, .04, .02, .01, .01])
TMB_LOGMEAN = np.log1p([9, 3, 5, 2, 2.3, 1.7, 1.7, 15])
TMB_LOGSD = np.full(8, 0.6)
FILLER = ("patient presented with metastatic carcinoma of unknown primary biopsy shows poorly "
          "differentiated tumour cells history reviewed scan performed").split()


def stage1_weights() -> tuple[np.ndarray, np.ndarray]:
    n_text = len(TEXT_FIELDS) * (DIM + 1)
    W = np.zeros((8, n_text + 2 * len(IHC)))
    for k, p in KEYWORDS.items():
        p = np.array(p)
        w = np.log(p / p.mean())
        for j in range(len(TEXT_FIELDS)):
            W[:, j * (DIM + 1) + bucket(k, DIM)] += w
    for i, p in enumerate(IHC.values()):
        p = np.array(p)
        col = n_text + 2 * i
        W[:, col] = 0.5 * (np.log(p) - np.log(1 - p))          # value feature (+1 / -1 / 0)
        W[:, col + 1] = 0.5 * (np.log(p) + np.log(1 - p))      # tested indicator
    return W, np.log(PRIOR)


def write(out: Path, W, b, cal1, cal2, change_w, change_b, threshold, metrics) -> None:
    out.mkdir(parents=True, exist_ok=True)
    np.savez_compressed(out / "stage1.npz", W=W, b=b)
    np.savez_compressed(out / "stage2.npz", gene_rate=np.array(list(GENES.values())), msi_rate=MSI,
             tmb_logmean=TMB_LOGMEAN, tmb_logsd=TMB_LOGSD)
    np.savez_compressed(out / "change.npz", w=change_w, b=np.array(change_b))
    manifest = {
        "format": artifact_mod.FORMAT,
        "version": "demo-2026.12",
        "demo": True,
        "note": "Synthetic demo model. Replace with the artifact exported from CUP_multimodal_pipeline.",
        "sites": SITES,
        "ihc_markers": list(IHC),
        "gene_universe": list(GENES),
        "text_fields": TEXT_FIELDS,
        "text_encoder": {"type": "hashing", "dim": DIM},
        "stage1": {"temperature": cal1[0], "conformal_qhat": cal1[1], "target_coverage": TARGET},
        "stage2": {"temperature": cal2[0], "conformal_qhat": cal2[1], "target_coverage": TARGET},
        "change_predictor": {"threshold": threshold},
        "metrics": metrics,
    }
    (out / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")


def simulate(rng, n):
    cases = []
    for _ in range(n):
        y = rng.choice(8, p=PRIOR)
        present = [f for f in TEXT_FIELDS if rng.random() < 0.75] or ["pathology_report"]
        texts = {f: list(rng.choice(FILLER, 6)) for f in present}
        if present:
            for k, p in KEYWORDS.items():
                if rng.random() < 0.45 * p[y]:
                    texts[present[rng.integers(len(present))]].append(k)
        ihc = {}
        n_tested = rng.choice([0, 2, 4, 8, 17], p=[.15, .25, .3, .2, .1])
        for m in rng.choice(list(IHC), n_tested, replace=False):
            pos = rng.random() < IHC[m][y]
            if rng.random() < 0.08:  # staining / reading error
                pos = not pos
            ihc[m] = "positive" if pos else "negative"
        req = Stage1Request(**{f: " ".join(t) for f, t in texts.items()}, ihc=ihc)
        big = rng.random() < 0.5
        genes = {}
        for g, r in GENES.items():
            tested = big or rng.random() < 0.6
            genes[g] = GeneCall(tested=tested, status=("altered" if rng.random() < r[y] else "not_altered") if tested else None)
        ngs = NgsInput(genes=genes, panel_size_mb=1.5 if big else 0.8,
                       tmb=max(0.0, float(np.expm1(rng.normal(TMB_LOGMEAN[y], 0.6)))),
                       msi="MSI-H" if rng.random() < MSI[y] else "MSS")
        cases.append((y, req, ngs))
    return cases


def fit_temperature(logits: np.ndarray, y: np.ndarray) -> float:
    best = (math.inf, 1.0)
    for t in np.arange(0.5, 4.01, 0.05):
        z = logits / t
        z = z - z.max(1, keepdims=True)
        nll = -(z[np.arange(len(y)), y] - np.log(np.exp(z).sum(1))).mean()
        best = min(best, (nll, float(t)))
    return round(best[1], 3)


def conformal_qhat(p: np.ndarray, y: np.ndarray) -> float:
    scores = 1 - p[np.arange(len(y)), y]
    n = len(scores)
    level = min(1.0, math.ceil((n + 1) * TARGET) / n)
    return round(float(np.quantile(scores, level, method="higher")), 4)


def fit_logistic(X, y, steps=4000, lr=0.5):
    w, b = np.zeros(X.shape[1]), 0.0
    for _ in range(steps):
        p = 1 / (1 + np.exp(-(X @ w + b)))
        g = p - y
        w -= lr * (X.T @ g / len(y) + 1e-3 * w)
        b -= lr * g.mean()
    return w, b


def auc(score, y):
    order = np.argsort(score)
    ranks = np.empty(len(score))
    ranks[order] = np.arange(1, len(score) + 1)
    pos = y == 1
    return float((ranks[pos].sum() - pos.sum() * (pos.sum() + 1) / 2) / (pos.sum() * (~pos).sum()))


def main(out: Path) -> None:
    rng = np.random.default_rng(7)
    W, b = stage1_weights()
    # Provisional files so the real Predictor code computes the features we calibrate on.
    write(out, W, b, (1.0, 1.0), (1.0, 1.0), np.zeros(6), 0.0, 0.5, {})
    pred = Predictor(artifact_mod.load(out), encoders.build({"type": "hashing", "dim": DIM}))

    cases = simulate(rng, 6000)
    y = np.array([c[0] for c in cases])
    raw = np.array([W @ pred.features(pred.prepare_stage1(c[1])) + b for c in cases])
    fit, cal, test = slice(0, 2000), slice(2000, 4000), slice(4000, 6000)

    t1 = fit_temperature(raw[fit], y[fit])
    p1 = np.array([softmax(r / t1) for r in raw])
    q1 = conformal_qhat(p1[cal], y[cal])

    ll = np.array([pred.ngs_loglik(pred.prepare_ngs(c[2])[0], c[2]) for c in cases])
    post = np.log(np.clip(p1, 1e-12, 1)) + ll
    t2 = fit_temperature(post[fit], y[fit])
    p2 = np.array([softmax(r / t2) for r in post])
    q2 = conformal_qhat(p2[cal], y[cal])

    sets1 = [conformal_set(p, q1, SITES) for p in p1]
    sets2 = [conformal_set(p, q2, SITES) for p in p2]
    changed = np.array([
        int(np.argmax(a) != np.argmax(c) or len(s2) < len(s1)) for a, c, s1, s2 in zip(p1, p2, sets1, sets2)
    ])
    feats = np.array([
        pred.change_features(p, s, pred.inputs_present(pred.prepare_stage1(c[1]), None))
        for p, s, c in zip(p1, sets1, cases)
    ])
    cw, cb = fit_logistic(feats[fit], changed[fit])
    chance = 1 / (1 + np.exp(-(feats @ cw + cb)))
    threshold = 0.5

    def coverage(sets, sl):
        return float(np.mean([SITES[t] in s for t, s in zip(y[sl], sets[sl])]))

    metrics = {
        "data": "6000 synthetic cases (2000 fit / 2000 calibrate / 2000 test)",
        "stage1": {"top1_accuracy": round(float((p1[test].argmax(1) == y[test]).mean()), 3),
                   "coverage": round(coverage(sets1, test), 3),
                   "mean_set_size": round(float(np.mean([len(s) for s in sets1[test]])), 2)},
        "stage2": {"top1_accuracy": round(float((p2[test].argmax(1) == y[test]).mean()), 3),
                   "coverage": round(coverage(sets2, test), 3),
                   "mean_set_size": round(float(np.mean([len(s) for s in sets2[test]])), 2)},
        "change_predictor": {"auc": round(auc(chance[test], changed[test]), 3),
                             "base_rate": round(float(changed[test].mean()), 3)},
    }
    write(out, W, b, (t1, q1), (t2, q2), cw, cb, threshold, metrics)
    print(json.dumps({"T1": t1, "qhat1": q1, "T2": t2, "qhat2": q2, **metrics}, indent=2))


if __name__ == "__main__":
    main(Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "artifacts" / "demo")
