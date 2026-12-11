# Utsho CUP service

Tissue-of-origin prediction for cancer of unknown primary (CUP). It runs as a small FastAPI service next to the Spring Boot backend. The frontend reaches it at `/cup` through the Vite proxy.

**Decision support only, not a diagnosis.** The 90% coverage is an average over past cases and may be lower at a new hospital.

## Run it

```powershell
cd cup-service
python -m venv .venv
.\.venv\Scripts\python -m pip install -r requirements.txt
.\.venv\Scripts\python -m uvicorn app.main:app --port 8000 --http h11
# --http h11: the Spring backend's Java HttpClient offers an h2c upgrade; the httptools parser then drops the POST body (422).
```

Tests: `.\.venv\Scripts\python -m pytest -q`

| Env var | Default | What |
|---|---|---|
| `CUP_ARTIFACT_DIR` | `artifacts/demo` | Model folder to load |
| `CUP_DB` | `data/cup.db` | SQLite file for cases and the prediction log |
| `CUP_CORS` | `http://localhost:5173` | Allowed browser origins |

## The demo model

`artifacts/demo` is **not** the trained pipeline. It's a naive-Bayes model built from rough marker and mutation frequencies. It was calibrated on 6000 synthetic cases with temperature scaling and split conformal (90%) per stage. A change predictor was then fitted on the same cases. Every response says `demo: true`, and the UI shows a banner. To rebuild it: `python scripts/make_demo_artifact.py`.

## Putting the trained Colab model in

Export the notebook's final model as a folder in format `utsho-cup-linear-v1` and point `CUP_ARTIFACT_DIR` at it:

```
manifest.json
  format: "utsho-cup-linear-v1", version, demo: false
  sites:          8 names, in the model's output order
  ihc_markers:    17 names
  gene_universe:  fixed gene list
  text_fields:    ["clinical_notes", "pathology_report", "pet_ct_report"]
  text_encoder:   {"type": "clinicalbert", "model": "emilyalsentzer/Bio_ClinicalBERT", "dim": 768}
                  or {"type": "hashing", "dim": N}
  stage1:  {temperature, conformal_qhat, target_coverage: 0.9}
  stage2:  {temperature, conformal_qhat, target_coverage: 0.9}
  change_predictor: {threshold}
  metrics: anything you want shown in /model
stage1.npz   W [n_sites x n_features], b [n_sites]
             features = for each text field: [embedding (dim), present flag]
                        then for each IHC marker: [value (+1 / -1 / 0 equivocal), tested flag]
stage2.npz   gene_rate [n_genes x n_sites]   P(altered | site), strictly between 0 and 1
             msi_rate, tmb_logmean, tmb_logsd [n_sites]   (log1p(TMB))
change.npz   w [6], b   logistic over: 1-top1, top1-top2, normalised entropy,
                        set size / n_sites, missing text fields / 3, IHC tested fraction
```

If the notebook's Stage-1 head isn't linear, export its logits layer the same way, or swap `Predictor.stage1` for a loader of your own. The rest (calibration, conformal sets, the Stage-2 update and the wait rule) stays the same. ClinicalBERT needs `pip install -r requirements-bert.txt`.

## How a prediction works

- **Stage 1 (Day 0):** logits = `W·x + b`, then softmax(logits / T1).
- **Stage 2 (NGS):** a Bayesian update of the stored Stage-1 probabilities: `softmax((log p1 + log-likelihood of the NGS) / T2)`. Only tested genes count. An untested gene is `null`, never "not altered". TMB counts less on panels under 1 Mb.
- **Plausible sites:** every site with `1 - p <= qhat` for that stage. The list is never empty.
- **Recommendation (Stage 1):** WAIT_FOR_NGS if the change chance is at least the threshold. Otherwise ACT_NOW if one site is plausible, or TUMOUR_BOARD if several are. Stage 2 gives ACT_NOW or TUMOUR_BOARD.
- **Leakage guard:** words that name a candidate site (lung, renal, pancreatic…) are masked before encoding, and the response lists them in `warnings`.

## API

| Method | Path | |
|---|---|---|
| GET | `/health` | `ready`, or 503 with `model_file_missing` / `artifact_invalid` / `clinicalbert_unavailable` |
| GET | `/model` | Sites, markers, genes, version, demo flag, metrics |
| POST | `/predict/stage1` | `{patient_id?, clinical_notes?, pathology_report?, pet_ct_report?, ihc: {MARKER: positive\|negative\|equivocal\|null}}` |
| POST | `/predict/stage2` | `{case_id, ngs: {genes: {GENE: {tested, status: altered\|not_altered}}, panel_size_mb?, tmb?, msi?: MSI-H\|MSS}}` |
| GET | `/cases?patient_id=` | A patient's cases, newest first |
| GET | `/cases/{case_id}` | One case with both stages and their inputs |

Errors always come back as `{code, message, errors?}`. A 422 means the inputs need fixing: an unknown gene or marker, an empty report, nothing to predict from, or a tested gene with no result. A 404 means the case wasn't found. A 503 means the model isn't available.

Every case stores its Stage-1 input and result, so Stage 2 updates the stored Stage 1 rather than starting again. Every prediction is written to `prediction_log` with the model version (`version+fingerprint`), a hash of the input, the leading site, the plausible list and the recommendation.
