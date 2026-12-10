package com.Digi_Med.Hospital.Management.models;

/**
 * Staff roles. DOCTOR = oncologist / board chair; NURSE = clinical staff incl. front-desk duties;
 * ADMIN = front desk, tumour board coordinator, AI auditor and user administration (no clinical access).
 */
public enum Role {
    DOCTOR, NURSE, ADMIN;

    public boolean isClinical() {
        return this == DOCTOR || this == NURSE;
    }
}
