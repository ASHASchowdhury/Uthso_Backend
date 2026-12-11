"""Text encoders. The artifact says which one the model was trained with."""
from __future__ import annotations

import hashlib
import re

import numpy as np

TOKEN = re.compile(r"[a-z0-9][a-z0-9\-\+]*")


class EncoderError(Exception):
    """ClinicalBERT (or another encoder) could not be loaded or run."""

    def __init__(self, message: str):
        super().__init__(message)
        self.code = "clinicalbert_unavailable"
        self.message = message


def tokens(text: str) -> list[str]:
    words = TOKEN.findall(text.lower())
    return words + [f"{a} {b}" for a, b in zip(words, words[1:])]


def bucket(term: str, dim: int) -> int:
    return int.from_bytes(hashlib.md5(term.encode()).digest()[:4], "little") % dim


class HashingEncoder:
    """Bag of unigrams and bigrams hashed into `dim` bins, binary presence."""

    def __init__(self, dim: int):
        self.dim = dim

    def encode(self, text: str) -> np.ndarray:
        v = np.zeros(self.dim)
        for t in tokens(text):
            v[bucket(t, self.dim)] = 1.0
        return v


class ClinicalBertEncoder:
    """Mean-pooled last hidden state, the way the notebook embeds reports."""

    def __init__(self, model_name: str, dim: int):
        self.dim = dim
        try:
            import torch  # noqa: F401
            from transformers import AutoModel, AutoTokenizer
        except ImportError as exc:
            raise EncoderError(
                "ClinicalBERT needs the 'torch' and 'transformers' packages. "
                "Install them with: pip install -r requirements-bert.txt"
            ) from exc
        try:
            self.tok = AutoTokenizer.from_pretrained(model_name)
            self.model = AutoModel.from_pretrained(model_name).eval()
        except Exception as exc:  # network, disk, corrupt weights
            raise EncoderError(f"ClinicalBERT '{model_name}' failed to load: {exc}") from exc
        hidden = self.model.config.hidden_size
        if hidden != dim:
            raise EncoderError(f"ClinicalBERT gives {hidden}-dim vectors but the artifact expects {dim}.")

    def encode(self, text: str) -> np.ndarray:
        import torch

        try:
            batch = self.tok(text, truncation=True, max_length=512, return_tensors="pt")
            with torch.no_grad():
                out = self.model(**batch).last_hidden_state
            mask = batch["attention_mask"].unsqueeze(-1)
            return ((out * mask).sum(1) / mask.sum(1)).squeeze(0).numpy()
        except Exception as exc:
            raise EncoderError(f"ClinicalBERT failed while reading a report: {exc}") from exc


def build(spec: dict):
    kind = spec.get("type")
    if kind == "hashing":
        return HashingEncoder(int(spec["dim"]))
    if kind == "clinicalbert":
        return ClinicalBertEncoder(spec.get("model", "emilyalsentzer/Bio_ClinicalBERT"), int(spec["dim"]))
    raise EncoderError(f"Unknown text encoder '{kind}' in the artifact.")
