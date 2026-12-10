package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.PatientDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Computes list flags for a page of patients with four batched queries (no N+1).
 * Every flag carries a word as well as a tone, so colour is never the only signal.
 */
@Component
@RequiredArgsConstructor
public class PatientFlags {

    public static final PatientDtos.Flag CRITICAL = new PatientDtos.Flag("CRITICAL_LAB", "Critical lab", "brick", "results");
    public static final PatientDtos.Flag CUP_DECISION = new PatientDtos.Flag("CUP_DECISION", "CUP decision", "teal", "cup");
    public static final PatientDtos.Flag DISAGREE = new PatientDtos.Flag("MODELS_DISAGREE", "Models disagree", "gold", "cup");
    public static final PatientDtos.Flag INCOMPLETE = new PatientDtos.Flag("INCOMPLETE_WORKUP", "Incomplete work-up", "gold", "fix");

    private final NamedParameterJdbcTemplate jdbc;

    public Map<Long, List<PatientDtos.Flag>> flagsFor(Collection<Long> patientIds) {
        if (patientIds.isEmpty()) {
            return Map.of();
        }
        MapSqlParameterSource p = new MapSqlParameterSource("ids", patientIds);
        Set<Long> critical = ids("""
                SELECT DISTINCT l.patient_id FROM lab_results l WHERE l.patient_id IN (:ids)
                  AND l.critical = TRUE AND l.acknowledged_at IS NULL AND l.entered_in_error = FALSE""", p);
        Set<Long> awaiting = ids("SELECT c.patient_id FROM cup_cases c WHERE c.patient_id IN (:ids) AND c.status = 'RUN'", p);
        Set<Long> disagree = ids("""
                SELECT c.patient_id FROM cup_cases c JOIN cup_predictions pr ON pr.case_id = c.id
                WHERE c.patient_id IN (:ids) AND c.status = 'RUN' AND pr.agreement = 'DISAGREE'
                  AND pr.id = (SELECT MAX(p2.id) FROM cup_predictions p2 WHERE p2.case_id = c.id)""", p);
        Set<Long> incomplete = ids("""
                SELECT pt.id FROM patients pt WHERE pt.id IN (:ids) AND pt.cup = TRUE
                  AND NOT EXISTS (SELECT 1 FROM cup_cases c WHERE c.patient_id = pt.id AND c.status IN ('DECIDED', 'BOARD'))
                  AND (NOT EXISTS (SELECT 1 FROM pathology_reports r WHERE r.patient_id = pt.id AND r.entered_in_error = FALSE)
                       OR NOT EXISTS (SELECT 1 FROM pathology_reports r JOIN ihc_results i ON i.pathology_report_id = r.id
                                      WHERE r.patient_id = pt.id AND r.entered_in_error = FALSE AND i.result <> 'NOT_TESTED'))""", p);

        Map<Long, List<PatientDtos.Flag>> out = new HashMap<>();
        for (Long id : patientIds) {
            List<PatientDtos.Flag> flags = new ArrayList<>();
            if (critical.contains(id)) flags.add(CRITICAL);
            if (disagree.contains(id)) flags.add(DISAGREE);
            else if (awaiting.contains(id)) flags.add(CUP_DECISION);
            if (incomplete.contains(id)) flags.add(INCOMPLETE);
            if (!flags.isEmpty()) out.put(id, flags);
        }
        return out;
    }

    private Set<Long> ids(String sql, MapSqlParameterSource params) {
        return new HashSet<>(jdbc.queryForList(sql, params, Long.class));
    }
}
