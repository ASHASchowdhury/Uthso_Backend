import json
import shutil
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parent.parent
DEMO = ROOT / "artifacts" / "demo"

LUNG = {
    "patient_id": "1",
    "clinical_notes": "58 year old smoker with weight loss and cough.",
    "pathology_report": "Poorly differentiated adenocarcinoma in a cervical node.",
    "pet_ct_report": "FDG avid mediastinal lymphadenopathy and adrenal lesion.",
    "ihc": {"CK7": "positive", "CK20": "negative", "TTF1": "positive", "NAPSIN_A": "positive"},
}
VAGUE = {
    "patient_id": "2",
    "pathology_report": "Adenocarcinoma, poorly differentiated, in a liver biopsy.",
    "ihc": {"CK7": "positive"},
}


def client(tmp_path, monkeypatch, artifact=DEMO):
    monkeypatch.setenv("CUP_ARTIFACT_DIR", str(artifact))
    monkeypatch.setenv("CUP_DB", str(tmp_path / "cup.db"))
    from app.main import app
    return TestClient(app)


@pytest.fixture
def api(tmp_path, monkeypatch):
    with client(tmp_path, monkeypatch) as c:
        yield c


def test_health_and_model(api):
    assert api.get("/health").json()["status"] == "ready"
    m = api.get("/model").json()
    assert len(m["sites"]) == 8 and len(m["ihc_markers"]) == 17 and m["demo"] is True


def test_stage1_shape(api):
    r = api.post("/predict/stage1", json=LUNG)
    assert r.status_code == 201
    case = r.json()
    s1 = case["stage1"]
    assert case["stage"] == 1 and s1["stage"] == 1
    assert abs(sum(x["probability"] for x in s1["probabilities"]) - 1) < 1e-3
    assert len(s1["top3"]) == 3 and s1["top3"][0]["site"] == "Lung"
    assert s1["prediction_set"]["target_coverage"] == 0.9 and s1["prediction_set"]["sites"]
    assert 0 <= s1["ngs_change_chance"] <= 1
    assert s1["recommendation"]["code"] in {"ACT_NOW", "WAIT_FOR_NGS", "TUMOUR_BOARD"}
    assert s1["inputs_present"]["ihc"] == {"tested": 4, "of": 17, "positive": ["CK7", "TTF1", "NAPSIN_A"]}
    assert "NGS" in s1["inputs_missing"]
    assert "_p" not in s1


def test_vague_case_is_not_act_now(api):
    s1 = api.post("/predict/stage1", json=VAGUE).json()["stage1"]
    assert len(s1["prediction_set"]["sites"]) > 1
    assert s1["recommendation"]["code"] in {"WAIT_FOR_NGS", "TUMOUR_BOARD"}
    assert "Clinical notes" in s1["inputs_missing"] and "PET-CT report" in s1["inputs_missing"]


def test_leakage_guard_masks_site_names(api):
    body = {**VAGUE, "clinical_notes": "Known renal mass, likely kidney primary."}
    s1 = api.post("/predict/stage1", json=body).json()["stage1"]
    assert any("kidney" in w and "renal" in w and "candidate site" in w for w in s1["warnings"])
    clean = api.post("/predict/stage1", json={**VAGUE, "clinical_notes": "Known [site] mass, likely [site] primary."}).json()
    assert clean["stage1"]["probabilities"] == s1["probabilities"]


def test_input_errors(api):
    r = api.post("/predict/stage1", json={"pathology_report": "   "})
    assert r.status_code == 422 and "pathology_report" in r.json()["errors"]
    r = api.post("/predict/stage1", json={})
    assert r.status_code == 422 and "inputs" in r.json()["errors"]
    r = api.post("/predict/stage1", json={"ihc": {"CK99": "positive"}})
    assert r.status_code == 422 and "CK99" in r.json()["errors"]["ihc"]
    r = api.post("/predict/stage1", json={"ihc": {"CK7": "maybe"}})
    assert r.status_code == 422


def test_stage2_bayesian_update_and_untested_genes(api):
    case = api.post("/predict/stage1", json=VAGUE).json()
    ngs = {"genes": {"KRAS": {"tested": True, "status": "altered"},
                     "SMAD4": {"tested": True, "status": "altered"},
                     "CDKN2A": {"tested": True, "status": "altered"},
                     "APC": {"tested": True, "status": "not_altered"},
                     "VHL": {"tested": False}},
           "panel_size_mb": 0.8, "tmb": 1.5, "msi": "MSS"}
    r = api.post("/predict/stage2", json={"case_id": case["case_id"], "ngs": ngs})
    assert r.status_code == 200, r.text
    out = r.json()
    s2 = out["stage2"]
    assert out["stage"] == 2 and s2["stage"] == 2
    assert s2["top3"][0]["site"] == "Pancreatobiliary"
    assert s2["inputs_present"]["ngs"]["tested_genes"] == 4
    c = s2["comparison"]
    assert c["set_before"] == out["stage1"]["prediction_set"]["sites"]
    assert len(c["set_after"]) <= len(c["set_before"])
    assert s2["ngs_change_chance"] is None and s2["recommendation"]["code"] != "WAIT_FOR_NGS"
    # Stage 1 stays as it was.
    again = api.get(f"/cases/{case['case_id']}").json()
    assert again["stage1"]["probabilities"] == case["stage1"]["probabilities"]


def test_untested_gene_is_null_not_negative(api):
    """Marking a gene untested must give the same answer as leaving it out entirely."""
    case = api.post("/predict/stage1", json=VAGUE).json()["case_id"]
    a = api.post("/predict/stage2", json={"case_id": case, "ngs": {
        "genes": {"KRAS": {"tested": True, "status": "altered"}, "VHL": {"tested": False}}}}).json()
    b = api.post("/predict/stage2", json={"case_id": case, "ngs": {
        "genes": {"KRAS": {"tested": True, "status": "altered"}}}}).json()
    c = api.post("/predict/stage2", json={"case_id": case, "ngs": {
        "genes": {"KRAS": {"tested": True, "status": "altered"}, "VHL": {"tested": True, "status": "not_altered"}}}}).json()
    assert a["stage2"]["probabilities"] == b["stage2"]["probabilities"]
    assert a["stage2"]["probabilities"] != c["stage2"]["probabilities"]


def test_stage2_errors(api):
    case = api.post("/predict/stage1", json=VAGUE).json()["case_id"]
    r = api.post("/predict/stage2", json={"case_id": case, "ngs": {"genes": {"FAKE1": {"tested": True, "status": "altered"}}}})
    assert r.status_code == 422 and "FAKE1" in r.json()["errors"]["ngs.genes"]
    r = api.post("/predict/stage2", json={"case_id": case, "ngs": {"genes": {"KRAS": {"tested": True}}}})
    assert r.status_code == 422
    r = api.post("/predict/stage2", json={"case_id": case, "ngs": {"genes": {}}})
    assert r.status_code == 422
    r = api.post("/predict/stage2", json={"case_id": "cup_nope", "ngs": {"tmb": 3}})
    assert r.status_code == 404 and r.json()["code"] == "case_not_found"


def test_cases_and_log(api):
    a = api.post("/predict/stage1", json=LUNG).json()["case_id"]
    api.post("/predict/stage2", json={"case_id": a, "ngs": {"tmb": 10, "msi": "MSS"}})
    listed = api.get("/cases", params={"patient_id": "1"}).json()
    assert [c["case_id"] for c in listed] == [a]
    from app.main import state
    assert state.store.log_count(a) == 2


def test_missing_model_file(tmp_path, monkeypatch):
    broken = tmp_path / "art"
    shutil.copytree(DEMO, broken)
    (broken / "stage2.npz").unlink()
    with client(tmp_path, monkeypatch, broken) as c:
        h = c.get("/health")
        assert h.status_code == 503 and h.json()["code"] == "model_file_missing"
        r = c.post("/predict/stage1", json=LUNG)
        assert r.status_code == 503 and "stage2.npz" in r.json()["message"]


def test_clinicalbert_failure_is_clear(tmp_path, monkeypatch):
    art = tmp_path / "art"
    shutil.copytree(DEMO, art)
    m = json.loads((art / "manifest.json").read_text())
    m["text_encoder"] = {"type": "clinicalbert", "model": "not-a-real/model", "dim": 4096}
    (art / "manifest.json").write_text(json.dumps(m))
    with client(tmp_path, monkeypatch, art) as c:
        r = c.post("/predict/stage1", json=LUNG)
        assert r.status_code == 503 and r.json()["code"] == "clinicalbert_unavailable"
