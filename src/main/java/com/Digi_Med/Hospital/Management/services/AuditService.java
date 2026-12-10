package com.Digi_Med.Hospital.Management.services;

/** Writes the append-only audit log. Actions are upper-case verbs (VIEW, CREATE, SIGN, AI_RUN, ...). */
public interface AuditService {

    /** Joins the caller's transaction, so the audit row commits or rolls back with the change. */
    void record(String action, String entityType, Object entityId, Long patientId, String details);

    /** For reads: written in its own transaction (a view is not a write). */
    void recordView(String entityType, Object entityId, Long patientId, String details);

    /** For outcomes that must be logged even though the main transaction failed (e.g. AI run failure). */
    void recordIndependent(String action, String entityType, Object entityId, Long patientId, String details);
}
