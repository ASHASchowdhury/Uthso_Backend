"""Stage 1 / Stage 2 inference, calibration, conformal sets and the wait-for-NGS rule."""
from __future__ import annotations

import math
import re
from dataclasses import dataclass, field

import numpy as np

from .artifact import Artifact
from .schemas import NgsInput, Stage1Request

TEXT_LABELS = {
    "clinical_notes": "Clinical notes",
    "pathology_report": "Pathology report",
    "pet_ct_report": "PET-CT report",
}

# Words that name a candidate primary. Masked before encoding so a report that
# already states the answer cannot leak it into the model.
LEAKAGE_TERMS = {
    "Lung": r"lung|pulmonary|bronch\w*|nsclc|sclc",
    "Breast": r"breast|mammary|ductal carcinoma|lobular carcinoma",
    "Colorectal": r"colon|colonic|colorectal|rectal|rectum|sigmoid|caecal|cecal",
    "Pancreatobiliary": r"pancrea\w*|biliary|cholangio\w*|gallbladder|ampullary",
    "Ovary": r"ovary|ovarian|fallopian|adnexal",
    "Prostate": r"prostate|prostatic",
    "Kidney": r"kidney|renal",
    "Melanoma": r"melanoma",
}
LEAKAGE_RE = re.compile(r"\b(" + "|".join(LEAKAGE_TERMS.values()) + r")\b", re.IGNORECASE)


class InputProblem(Exception):
    """Request is well-formed JSON but clinically unusable. Maps to HTTP 422."""

    def __init__(self, errors: dict[str, str]):
        super().__init__("; ".join(f"{k}: {v}" for k, v in errors.items()))
        self.errors = errors


def softmax(z: np.ndarray) -> np.ndarray:
    z = z - z.max()
    e = np.exp(z)
    return e / e.sum()


def conformal_set(p: np.ndarray, qhat: float, sites: list[str]) -> list[str]:
    """LAC sets: keep every site whose non-conformity 1 - p is within the stage threshold."""
    keep = [i for i in np.argsort(-p) if 1 - p[i] <= qhat]
    if not keep:
        keep = [int(np.argmax(p))]
    return [sites[i] for i in keep]


@dataclass
class Prepared:
    texts: dict[str, str]
    ihc: dict[str, str]
    warnings: list[str] = field(default_factory=list)


class Predictor:
    def __init__(self, art: Artifact, encoder):
        self.art = art
        self.encoder = encoder

    # ---------- Stage 1 ----------
    def prepare_stage1(self, req: Stage1Request) -> Prepared:
        errors: dict[str, str] = {}
        texts: dict[str, str] = {}
        warnings: list[str] = []
        for f in self.art.text_fields:
            raw = getattr(req, f, None)
            if raw is None:
                continue
            if not raw.strip():
                errors[f] = f"{TEXT_LABELS.get(f, f)} is empty. Leave it out if it isn't available yet."
                continue
            masked, hits = LEAKAGE_RE.subn("[site]", raw)
            if hits:
                found = sorted({m.lower() for m in LEAKAGE_RE.findall(raw)})
                warnings.append(
                    f"{TEXT_LABELS.get(f, f)} mentions a candidate site ({', '.join(found)}). "
                    "Those words were hidden from the model, so a report can't hand it the answer."
                )
            texts[f] = masked

        unknown = sorted(set(req.ihc) - set(self.art.ihc_markers))
        if unknown:
            errors["ihc"] = f"Unknown IHC marker(s): {', '.join(unknown)}. Expected: {', '.join(self.art.ihc_markers)}."
        ihc = {m: v for m, v in req.ihc.items() if v is not None and m in self.art.ihc_markers}

        if not texts and not ihc and not errors:
            errors["inputs"] = "Add at least one report or one IHC result before asking for a prediction."
        if errors:
            raise InputProblem(errors)
        return Prepared(texts, ihc, warnings)

    def features(self, prep: Prepared) -> np.ndarray:
        parts = []
        for f in self.art.text_fields:
            if f in prep.texts:
                parts += [self.encoder.encode(prep.texts[f]), [1.0]]
            else:
                parts += [np.zeros(self.art.text_dim), [0.0]]
        value = {"positive": 1.0, "negative": -1.0, "equivocal": 0.0}
        for m in self.art.ihc_markers:
            v = prep.ihc.get(m)
            parts.append([value[v] if v else 0.0, 1.0 if v else 0.0])
        return np.concatenate([np.asarray(p, dtype=float) for p in parts])

    def stage1(self, req: Stage1Request) -> dict:
        prep = self.prepare_stage1(req)
        x = self.features(prep)
        logits = self.art.W1 @ x + self.art.b1
        p = softmax(logits / self.art.stage1.temperature)
        pset = conformal_set(p, self.art.stage1.qhat, self.art.sites)
        present = self.inputs_present(prep, None)
        chance = self.change_chance(p, pset, present)
        return {
            "stage": 1,
            "probabilities": self._ranked(p),
            "top3": self._ranked(p)[:3],
            "prediction_set": self._set_block(pset, self.art.stage1),
            "ngs_change_chance": round(chance, 4),
            "recommendation": self.recommend(1, chance, pset),
            "inputs_present": present,
            "inputs_missing": self._missing(present),
            "warnings": prep.warnings,
            "_p": p.tolist(),
        }

    # ---------- Stage 2 ----------
    def prepare_ngs(self, ngs: NgsInput) -> tuple[dict[str, float | None], list[str]]:
        unknown = sorted(set(ngs.genes) - set(self.art.genes))
        if unknown:
            raise InputProblem({"ngs.genes": f"Gene(s) not in the model's gene list: {', '.join(unknown)}."})
        warnings: list[str] = []
        calls: dict[str, float | None] = {g: None for g in self.art.genes}  # untested stays None, never 0
        for g, call in ngs.genes.items():
            if not call.tested:
                if call.status is not None:
                    warnings.append(f"{g} was marked as not on the panel, so its result was ignored.")
                continue
            if call.status is None:
                raise InputProblem({f"ngs.genes.{g}": f"{g} is marked as tested but has no result."})
            calls[g] = 1.0 if call.status == "altered" else 0.0
        if all(v is None for v in calls.values()) and ngs.tmb is None and ngs.msi is None:
            raise InputProblem({"ngs": "The NGS report has no tested genes, TMB or MSI. Nothing to update with."})
        return calls, warnings

    def ngs_loglik(self, calls: dict[str, float | None], ngs: NgsInput) -> np.ndarray:
        a = self.art
        ll = np.zeros(len(a.sites))
        for i, g in enumerate(a.genes):
            v = calls[g]
            if v is None:
                continue
            r = a.gene_rate[i]
            ll += np.log(r) if v == 1.0 else np.log(1 - r)
        if ngs.msi is not None:
            ll += np.log(a.msi_rate) if ngs.msi == "MSI-H" else np.log(1 - a.msi_rate)
        if ngs.tmb is not None:
            # Small panels estimate TMB poorly, so their TMB counts for less.
            weight = min(1.0, (ngs.panel_size_mb or 1.0) / 1.0)
            z = (math.log1p(ngs.tmb) - a.tmb_logmean) / a.tmb_logsd
            ll += weight * (-0.5 * z**2 - np.log(a.tmb_logsd))
        return ll

    def stage2(self, stage1_result: dict, ngs: NgsInput) -> dict:
        calls, warnings = self.prepare_ngs(ngs)
        prior = np.asarray(stage1_result["_p"], dtype=float)
        if prior.shape != (len(self.art.sites),):
            raise InputProblem({"case_id": "This case was scored with a model that has a different site list."})
        ll = self.ngs_loglik(calls, ngs)
        p = softmax((np.log(np.clip(prior, 1e-12, 1)) + ll) / self.art.stage2.temperature)
        pset = conformal_set(p, self.art.stage2.qhat, self.art.sites)

        before_set = stage1_result["prediction_set"]["sites"]
        before_top = stage1_result["top3"][0]["site"]
        after_top = self.art.sites[int(np.argmax(p))]
        tested = sum(v is not None for v in calls.values())
        present = dict(stage1_result["inputs_present"])
        present["ngs"] = {
            "tested_genes": tested,
            "of": len(self.art.genes),
            "altered": [g for g, v in calls.items() if v == 1.0],
            "tmb": ngs.tmb is not None,
            "msi": ngs.msi is not None,
            "panel_size_mb": ngs.panel_size_mb,
        }
        shift = {
            s: round(float(p[i] - prior[i]), 4) for i, s in enumerate(self.art.sites)
        }
        return {
            "stage": 2,
            "probabilities": self._ranked(p),
            "top3": self._ranked(p)[:3],
            "prediction_set": self._set_block(pset, self.art.stage2),
            "ngs_change_chance": None,
            "recommendation": self.recommend(2, None, pset),
            "inputs_present": present,
            "inputs_missing": self._missing(present),
            "warnings": warnings,
            "comparison": {
                "stage1_top1": before_top,
                "stage2_top1": after_top,
                "top1_changed": before_top != after_top,
                "set_before": before_set,
                "set_after": pset,
                "set_shrank": len(pset) < len(before_set),
                "probability_shift": shift,
            },
            "_p": p.tolist(),
        }

    # ---------- wait-for-NGS ----------
    def change_features(self, p: np.ndarray, pset: list[str], present: dict) -> np.ndarray:
        s = np.sort(p)[::-1]
        entropy = float(-(p * np.log(np.clip(p, 1e-12, 1))).sum() / math.log(len(p)))
        missing = sum(not present[f] for f in self.art.text_fields)
        return np.array([
            1 - s[0],
            s[0] - s[1],
            entropy,
            len(pset) / len(p),
            missing / len(self.art.text_fields),
            present["ihc"]["tested"] / present["ihc"]["of"],
        ])

    def change_chance(self, p: np.ndarray, pset: list[str], present: dict) -> float:
        z = float(self.art.change_w @ self.change_features(p, pset, present) + self.art.change_b)
        return 1 / (1 + math.exp(-z))

    def recommend(self, stage: int, chance: float | None, pset: list[str]) -> dict:
        n = len(pset)
        sites = " and ".join(pset) if n <= 2 else ", ".join(pset[:-1]) + f" and {pset[-1]}"
        if stage == 1 and chance is not None and chance >= self.art.change_threshold:
            return {
                "code": "WAIT_FOR_NGS",
                "label": "Wait for NGS",
                "reason": f"There is a real chance ({_odds(chance)}) that NGS changes the leading site "
                          f"or narrows the list. If treatment can safely wait, wait.",
            }
        if n == 1:
            extra = f" NGS {_unlikely(chance)} to change this ({_odds(chance)})." if chance is not None else ""
            return {
                "code": "ACT_NOW",
                "label": "Act now",
                "reason": f"Only {pset[0]} is plausible at the 90% coverage target.{extra}",
            }
        extra = f" NGS {_unlikely(chance)} to settle it ({_odds(chance)})." if chance is not None else ""
        return {
            "code": "TUMOUR_BOARD",
            "label": "Take to tumour board",
            "reason": f"{n} sites are still plausible: {sites}.{extra} A team decision is safer than the model's top pick.",
        }

    # ---------- helpers ----------
    def inputs_present(self, prep: Prepared, ngs) -> dict:
        out = {f: f in prep.texts for f in self.art.text_fields}
        out["ihc"] = {
            "tested": len(prep.ihc),
            "of": len(self.art.ihc_markers),
            "positive": [m for m, v in prep.ihc.items() if v == "positive"],
        }
        out["ngs"] = None
        return out

    def _missing(self, present: dict) -> list[str]:
        miss = [TEXT_LABELS.get(f, f) for f in self.art.text_fields if not present[f]]
        if present["ihc"]["tested"] == 0:
            miss.append("IHC panel")
        elif present["ihc"]["tested"] < present["ihc"]["of"]:
            miss.append(f"{present['ihc']['of'] - present['ihc']['tested']} IHC markers not done")
        if not present.get("ngs"):
            miss.append("NGS")
        return miss

    def _ranked(self, p: np.ndarray) -> list[dict]:
        order = np.argsort(-p)
        return [{"site": self.art.sites[i], "probability": round(float(p[i]), 4)} for i in order]

    @staticmethod
    def _set_block(pset: list[str], cal) -> dict:
        return {"sites": pset, "target_coverage": cal.target_coverage, "threshold": round(1 - cal.qhat, 4)}


def _unlikely(chance: float) -> str:
    return "is unlikely" if chance < 0.25 else "is less likely than not"


def _odds(chance: float | None) -> str:
    """Same wording as the frontend's inWords(): small chances out of 100, larger ones out of 10."""
    if chance is None:
        return ""
    if chance < 0.1:
        return f"about {max(1, round(chance * 100))} in 100"
    return f"about {min(10, round(chance * 10))} in 10"
