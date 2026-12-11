"""The /v1/predict contract the Spring backend calls (InferenceClient.PredictRequest / PredictResponse)."""
from tests.test_api import client

DAY0 = {
    "stage": 1, "sex": "M", "age": 55,
    "text": "Adenocarcinoma in a liver core biopsy. PET-CT: bulky [site] head mass, portocaval nodes.",
    "ihc": {"CK7": "POS", "CK20": "POS", "CDX2": "POS", "TTF-1": "NEG", "S100": "NEG"},
    "allowed_sites": ["LUNG", "COLORECTAL", "PANCREATOBILIARY", "PROSTATE", "KIDNEY", "MELANOMA"],
}


def test_stage1_uses_backend_vocabulary(tmp_path, monkeypatch):
    with client(tmp_path, monkeypatch) as c:
        r = c.post("/v1/predict", json=DAY0)
        assert r.status_code == 200, r.text
        body = r.json()
        assert set(body["probabilities"]) >= {"LUNG", "PANCREATOBILIARY"}
        assert abs(sum(body["probabilities"].values()) - 1) < 1e-6
        assert body["site_set"] and all(s in DAY0["allowed_sites"] for s in body["site_set"])
        assert body["recommendation"] in {"ACT_NOW", "WAIT_FOR_NGS", "TUMOUR_BOARD"}
        assert 0 <= body["ngs_change_chance"] <= 1
        assert body["model2"] is None
        assert any("S100" in w for w in body["warnings"])  # marker the model doesn't read


def test_stage2_updates_and_never_waits(tmp_path, monkeypatch):
    with client(tmp_path, monkeypatch) as c:
        req = {**DAY0, "stage": 2, "genes": ["KRAS", "TP53"], "cnvs": ["CDKN2A del"], "fusions": [],
               "tmb": 3.1, "msi": "MSS", "tested_genes": ["KRAS", "TP53", "CDKN2A", "SMAD4", "EGFR"], "panel_mb": 1.2}
        body = c.post("/v1/predict", json=req).json()
        assert body["recommendation"] in {"ACT_NOW", "TUMOUR_BOARD"}
        assert body["ngs_change_chance"] is None
        assert body["model2"]["probabilities"] == body["probabilities"]
        assert body["model1"]["probabilities"] != body["probabilities"]


def test_stage1_with_nothing_is_422(tmp_path, monkeypatch):
    with client(tmp_path, monkeypatch) as c:
        r = c.post("/v1/predict", json={"stage": 1, "text": "", "ihc": {}})
        assert r.status_code == 422


def test_nulls_from_jackson_are_read_as_empty(tmp_path, monkeypatch):
    with client(tmp_path, monkeypatch) as c:
        r = c.post("/v1/predict", json={"stage": 1, "sex": "MALE", "age": 55, "text": "adenocarcinoma in liver",
                                         "ihc": None, "genes": None, "cnvs": None, "fusions": None,
                                         "tmb": None, "msi": None, "signatures": None, "allowed_sites": None})
        assert r.status_code == 200, r.text
