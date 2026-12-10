-- PostgreSQL-only hardening (not run on the H2 test database).

-- The audit log is append-only: reject UPDATE and DELETE at the database level too.
CREATE OR REPLACE FUNCTION audit_events_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_events_no_update
    BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW EXECUTE FUNCTION audit_events_append_only();

-- Case-insensitive name search for the patients list (5,000+ rows, server-side paging).
CREATE INDEX ix_patients_name_lower ON patients (lower(full_name) varchar_pattern_ops);

-- Second line of defence against double booking (the service also locks the doctor row).
CREATE EXTENSION IF NOT EXISTS btree_gist;
ALTER TABLE appointments
    ADD CONSTRAINT ex_appointments_no_overlap
    EXCLUDE USING gist (doctor_id WITH =, tstzrange(start_at, end_at) WITH &&)
    WHERE (status IN ('BOOKED', 'CHECKED_IN', 'SEEN'));
