from __future__ import annotations

from typing import Literal, Optional

from pydantic import BaseModel, Field

IhcValue = Optional[Literal["positive", "negative", "equivocal"]]


class Stage1Request(BaseModel):
    patient_id: Optional[str] = Field(None, max_length=64)
    clinical_notes: Optional[str] = Field(None, max_length=20000)
    pathology_report: Optional[str] = Field(None, max_length=20000)
    pet_ct_report: Optional[str] = Field(None, max_length=20000)
    ihc: dict[str, IhcValue] = Field(default_factory=dict, description="Marker -> result; leave out or null if not done")


class GeneCall(BaseModel):
    tested: bool = Field(..., description="Was this gene on the panel?")
    status: Optional[Literal["altered", "not_altered"]] = None


class NgsInput(BaseModel):
    genes: dict[str, GeneCall] = Field(default_factory=dict)
    panel_size_mb: Optional[float] = Field(None, gt=0, le=60)
    tmb: Optional[float] = Field(None, ge=0, le=500, description="mutations per megabase")
    msi: Optional[Literal["MSI-H", "MSS"]] = None


class Stage2Request(BaseModel):
    case_id: str
    ngs: NgsInput
