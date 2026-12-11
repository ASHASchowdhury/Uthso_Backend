"""SQLite storage: one row per case (Stage 1 kept so Stage 2 can update it) and a prediction log."""
from __future__ import annotations

import hashlib
import json
import sqlite3
import threading
import uuid
from datetime import datetime, timezone
from pathlib import Path

SCHEMA = """
CREATE TABLE IF NOT EXISTS cases (
    id TEXT PRIMARY KEY,
    patient_id TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    stage INTEGER NOT NULL,
    stage1_input TEXT NOT NULL,
    stage1_result TEXT NOT NULL,
    stage1_model TEXT NOT NULL,
    stage2_input TEXT,
    stage2_result TEXT,
    stage2_model TEXT
);
CREATE INDEX IF NOT EXISTS cases_patient ON cases(patient_id);
CREATE TABLE IF NOT EXISTS prediction_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ts TEXT NOT NULL,
    case_id TEXT NOT NULL,
    stage INTEGER NOT NULL,
    model_version TEXT NOT NULL,
    input_sha256 TEXT NOT NULL,
    top1 TEXT NOT NULL,
    prediction_set TEXT NOT NULL,
    recommendation TEXT NOT NULL,
    result TEXT NOT NULL
);
"""


def now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


class Store:
    def __init__(self, path: str | Path):
        Path(path).parent.mkdir(parents=True, exist_ok=True) if str(path) != ":memory:" else None
        self.db = sqlite3.connect(str(path), check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.db.executescript(SCHEMA)
        self.lock = threading.Lock()

    def _log(self, case_id: str, stage: int, model: str, payload: dict, result: dict) -> None:
        digest = hashlib.sha256(json.dumps(payload, sort_keys=True).encode()).hexdigest()
        self.db.execute(
            "INSERT INTO prediction_log (ts, case_id, stage, model_version, input_sha256, top1, prediction_set, "
            "recommendation, result) VALUES (?,?,?,?,?,?,?,?,?)",
            (now(), case_id, stage, model, digest, result["top3"][0]["site"],
             json.dumps(result["prediction_set"]["sites"]), result["recommendation"]["code"], json.dumps(result)),
        )

    def create(self, patient_id: str | None, payload: dict, result: dict, model: str) -> str:
        case_id = "cup_" + uuid.uuid4().hex[:10]
        with self.lock, self.db:
            t = now()
            self.db.execute(
                "INSERT INTO cases (id, patient_id, created_at, updated_at, stage, stage1_input, stage1_result, "
                "stage1_model) VALUES (?,?,?,?,1,?,?,?)",
                (case_id, patient_id, t, t, json.dumps(payload), json.dumps(result), model),
            )
            self._log(case_id, 1, model, payload, result)
        return case_id

    def add_stage2(self, case_id: str, payload: dict, result: dict, model: str) -> None:
        with self.lock, self.db:
            self.db.execute(
                "UPDATE cases SET stage=2, updated_at=?, stage2_input=?, stage2_result=?, stage2_model=? WHERE id=?",
                (now(), json.dumps(payload), json.dumps(result), model, case_id),
            )
            self._log(case_id, 2, model, payload, result)

    def get(self, case_id: str) -> dict | None:
        row = self.db.execute("SELECT * FROM cases WHERE id=?", (case_id,)).fetchone()
        return dict(row) if row else None

    def for_patient(self, patient_id: str) -> list[dict]:
        rows = self.db.execute(
            "SELECT * FROM cases WHERE patient_id=? ORDER BY created_at DESC", (patient_id,)
        ).fetchall()
        return [dict(r) for r in rows]

    def recent(self, limit: int = 50) -> list[dict]:
        rows = self.db.execute("SELECT * FROM cases ORDER BY updated_at DESC LIMIT ?", (limit,)).fetchall()
        return [dict(r) for r in rows]

    def log_count(self, case_id: str | None = None) -> int:
        if case_id:
            return self.db.execute("SELECT COUNT(*) FROM prediction_log WHERE case_id=?", (case_id,)).fetchone()[0]
        return self.db.execute("SELECT COUNT(*) FROM prediction_log").fetchone()[0]
