package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.dtos.PatientDtos;
import com.Digi_Med.Hospital.Management.dtos.PatientRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.PatientResponseDTO;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.PatientRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.PatientService;
import com.Digi_Med.Hospital.Management.util.BdReference;
import com.Digi_Med.Hospital.Management.util.Masking;
import com.Digi_Med.Hospital.Management.util.NidCrypto;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PatientServiceImpl implements PatientService {

    private static final Pattern MRN = Pattern.compile("(?i)^PAT-\\d+$");
    private static final Map<String, String> SORTS = Map.of(
            "next_visit", "next_visit ASC NULLS LAST, p.full_name ASC",
            "name", "p.full_name ASC",
            "stage", "p.stage ASC NULLS LAST, p.full_name ASC");
    private static final Set<String> TABS = Set.of("mine", "treatment", "cup", "followup", "all");

    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final NamedParameterJdbcTemplate jdbc;
    private final PatientFlags patientFlags;
    private final NidCrypto nidCrypto;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    // ------------------------------------------------------------------ registration

    @Override
    @Transactional
    public PatientDtos.RegisterResponse registerPatient(PatientRegistrationRequest r) {
        Patient p = new Patient();
        p.setMrn(String.format("PAT-%04d", patientRepository.nextMrnNumber()));
        apply(p, r);
        p.setRegisteredById(currentUser.id());
        p.setCarePhase(r.referralReason() == Patient.ReferralReason.CUP_WORKUP ? Patient.CarePhase.CUP_WORKUP : Patient.CarePhase.WORKUP);
        p.setCup(r.referralReason() == Patient.ReferralReason.CUP_WORKUP);
        if (p.isCup()) {
            p.setDiagnosis("Cancer of unknown primary");
            p.setCurrentStep("Work-up: pathology and IHC");
        }
        patientRepository.save(p);
        audit.record("CREATE", "Patient", p.getId(), p.getId(), "mrn=" + p.getMrn() + ", consentResearch=" + p.isConsentResearch());
        return new PatientDtos.RegisterResponse(p.getId(), p.getMrn(), p.getLeadDoctor().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatientDtos.DuplicateMatch> findDuplicates(String name, LocalDate dob, String mobile, String nid) {
        Map<Long, Set<String>> hits = new LinkedHashMap<>();
        Map<Long, Patient> patients = new HashMap<>();
        if (mobile != null && !mobile.isBlank()) {
            patientRepository.findByMobile(BdReference.normalizeMobile(mobile)).forEach(p -> add(hits, patients, p, "MOBILE"));
        }
        if (name != null && !name.isBlank() && dob != null) {
            patientRepository.findByNameAndDob(name.trim(), dob).forEach(p -> add(hits, patients, p, "NAME_DOB"));
        }
        if (nid != null && !nid.isBlank()) {
            patientRepository.findByNidHash(nidCrypto.hash(nid)).forEach(p -> add(hits, patients, p, "NID"));
        }
        LocalDate today = today();
        return hits.entrySet().stream().map(e -> {
            Patient p = patients.get(e.getKey());
            int age = p.ageOn(today);
            int year = p.getCreatedAt().atZone(zone()).getYear();
            String why = String.join(", ", e.getValue().stream().map(PatientServiceImpl::matchWords).toList());
            String message = "%s, %d %s, %s. Registered %d (%s).".formatted(p.getFullName(), age, p.getSex().letter(), why, year, p.getMrn());
            return new PatientDtos.DuplicateMatch(p.getId(), p.getMrn(), p.getFullName(), age, p.getSex().letter(),
                    List.copyOf(e.getValue()), year, message);
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PatientDtos.NextMrn nextMrnPreview() {
        // Read the same sequence registration uses, without consuming a number. A preview only: another
        // registration may take this number first, so the real MRN is the one returned by POST /api/patients.
        Long next = jdbc.getJdbcTemplate().execute((java.sql.Connection c) -> {
            boolean postgres = c.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
            String sql = postgres
                    ? "SELECT CASE WHEN is_called THEN last_value + 1 ELSE last_value END FROM patient_mrn_seq"
                    : "SELECT BASE_VALUE FROM INFORMATION_SCHEMA.SEQUENCES WHERE UPPER(SEQUENCE_NAME) = 'PATIENT_MRN_SEQ'";
            try (var st = c.createStatement(); var rs = st.executeQuery(sql)) {
                return rs.next() ? rs.getLong(1) : 1001L;
            }
        });
        return new PatientDtos.NextMrn(String.format("PAT-%04d", next == null ? 1001 : next), true);
    }

    // ------------------------------------------------------------------ search and list

    @Override
    @Transactional(readOnly = true)
    public List<PatientDtos.SearchHit> search(String q) {
        if (q == null || q.trim().length() < 2) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = searchClause(q.trim(), params);
        params.addValue("limit", 10).addValue("offset", 0);
        String sql = "SELECT p.id, p.full_name, p.mrn, p.date_of_birth, p.sex, "
                + "CASE WHEN UPPER(p.mrn) = :mrnExact THEN 1 ELSE 0 END AS mrn_hit FROM patients p WHERE " + where
                + " ORDER BY mrn_hit DESC, p.full_name ASC LIMIT :limit OFFSET :offset";
        LocalDate today = today();
        return jdbc.query(sql, params, (rs, i) -> new PatientDtos.SearchHit(rs.getLong("id"), rs.getString("full_name"),
                rs.getString("mrn"), rs.getDate("date_of_birth").toLocalDate().until(today).getYears(),
                Sex.valueOf(rs.getString("sex")).letter()));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PatientDtos.PatientRow> list(String tab, String q, String sort, int page, Integer size) {
        String t = tab == null || tab.isBlank() ? (currentUser.get().doctorId() != null ? "mine" : "all") : tab.toLowerCase();
        if (!TABS.contains(t)) {
            throw new IllegalArgumentException("Unknown tab: " + tab);
        }
        String s = sort == null || sort.isBlank() ? "next_visit" : sort.toLowerCase();
        String order = SORTS.get(s);
        if (order == null) {
            throw new IllegalArgumentException("Unknown sort: " + sort);
        }
        Long doctorId = currentUser.get().doctorId();
        if ("mine".equals(t) && doctorId == null) {
            throw new BusinessRuleException("NOT_A_DOCTOR", "'My patients' is for doctors. Use 'All hospital'.");
        }
        int pageSize = PageResponse.size(size);
        int pageNo = Math.max(page, 0);

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("now", Timestamp.from(clock.instant()))
                .addValue("doctorId", doctorId == null ? -1L : doctorId)
                .addValue("limit", pageSize)
                .addValue("offset", pageNo * pageSize);
        String qClause = q == null || q.isBlank() ? "1=1" : searchClause(q.trim(), params);
        if (!params.hasValue("mrnExact")) {
            params.addValue("mrnExact", "");
        }
        String tabClause = tabClause(t);

        String sql = """
                SELECT p.id, p.full_name, p.mrn, p.date_of_birth, p.sex, p.diagnosis, p.stage, p.current_step, p.mobile,
                  (SELECT MIN(a.start_at) FROM appointments a WHERE a.patient_id = p.id AND a.start_at >= :now
                     AND a.status IN ('BOOKED', 'CHECKED_IN')) AS next_visit,
                  CASE WHEN EXISTS (SELECT 1 FROM lab_results l WHERE l.patient_id = p.id AND l.critical = TRUE
                     AND l.acknowledged_at IS NULL AND l.entered_in_error = FALSE) THEN 1 ELSE 0 END AS has_critical,
                  CASE WHEN UPPER(p.mrn) = :mrnExact THEN 1 ELSE 0 END AS mrn_hit
                FROM patients p
                WHERE p.status = 'ACTIVE' AND %s AND %s
                ORDER BY mrn_hit DESC, has_critical DESC, %s, p.id
                LIMIT :limit OFFSET :offset""".formatted(tabClause, qClause, order);

        LocalDate today = today();
        boolean clinical = currentUser.isClinical();
        List<RawRow> raw = jdbc.query(sql, params, (rs, i) -> {
            Timestamp next = rs.getTimestamp("next_visit");
            return new RawRow(rs.getLong("id"), rs.getString("full_name"), rs.getString("mrn"),
                    rs.getDate("date_of_birth").toLocalDate().until(today).getYears(),
                    Sex.valueOf(rs.getString("sex")).letter(), rs.getString("diagnosis"), rs.getString("stage"),
                    rs.getString("current_step"), next == null ? null : next.toInstant(), rs.getString("mobile"));
        });

        Map<Long, List<PatientDtos.Flag>> flags = clinical
                ? patientFlags.flagsFor(raw.stream().map(RawRow::id).toList())
                : Map.of();
        List<PatientDtos.PatientRow> rows = raw.stream().map(r -> clinical
                ? new PatientDtos.PatientRow(r.id, r.name, r.mrn, r.age, r.sex, r.diagnosis, r.stage, r.currentStep,
                r.nextVisit, r.mobile, flags.getOrDefault(r.id, List.of()))
                : new PatientDtos.PatientRow(r.id, r.name, r.mrn, r.age, r.sex, r.diagnosis, null, null,
                r.nextVisit, Masking.lastFour(r.mobile), List.of())).toList();

        Map<String, Long> counts = counts(qClause, params);
        return PageResponse.of(rows, pageNo, pageSize, counts.get(t), s, counts);
    }

    private Map<String, Long> counts(String qClause, MapSqlParameterSource params) {
        String sql = """
                SELECT COUNT(*) AS all_count,
                  SUM(CASE WHEN p.lead_doctor_id = :doctorId THEN 1 ELSE 0 END) AS mine,
                  SUM(CASE WHEN p.care_phase = 'TREATMENT' THEN 1 ELSE 0 END) AS treatment,
                  SUM(CASE WHEN p.care_phase = 'CUP_WORKUP' THEN 1 ELSE 0 END) AS cup,
                  SUM(CASE WHEN p.care_phase = 'FOLLOW_UP' THEN 1 ELSE 0 END) AS followup
                FROM patients p WHERE p.status = 'ACTIVE' AND %s""".formatted(qClause);
        return jdbc.queryForObject(sql, params, (rs, i) -> {
            Map<String, Long> m = new LinkedHashMap<>();
            m.put("mine", rs.getLong("mine"));
            m.put("treatment", rs.getLong("treatment"));
            m.put("cup", rs.getLong("cup"));
            m.put("followup", rs.getLong("followup"));
            m.put("all", rs.getLong("all_count"));
            return m;
        });
    }

    private static String tabClause(String tab) {
        return switch (tab) {
            case "mine" -> "p.lead_doctor_id = :doctorId";
            case "treatment" -> "p.care_phase = 'TREATMENT'";
            case "cup" -> "p.care_phase = 'CUP_WORKUP'";
            case "followup" -> "p.care_phase = 'FOLLOW_UP'";
            default -> "1=1";
        };
    }

    /** Name contains (case-insensitive), MRN exact, mobile contains (3+ digits). */
    private static String searchClause(String q, MapSqlParameterSource params) {
        params.addValue("mrnExact", q.toUpperCase(Locale.ROOT));
        params.addValue("nameLike", "%" + q.toLowerCase(Locale.ROOT).replace("%", "").replace("_", "") + "%");
        StringBuilder sb = new StringBuilder("(LOWER(p.full_name) LIKE :nameLike OR UPPER(p.mrn) = :mrnExact");
        String digits = q.replaceAll("[^0-9]", "");
        if (digits.length() >= 3 && !MRN.matcher(q).matches()) {
            params.addValue("phoneLike", "%" + digits + "%");
            sb.append(" OR p.mobile LIKE :phoneLike");
        }
        return sb.append(")").toString();
    }

    private record RawRow(Long id, String name, String mrn, int age, String sex, String diagnosis, String stage,
                          String currentStep, Instant nextVisit, String mobile) { }

    // ------------------------------------------------------------------ identity and updates

    @Override
    @Transactional(readOnly = true)
    public PatientResponseDTO getIdentity(Long id) {
        Patient p = load(id);
        audit.recordView("PatientIdentity", id, id, null);
        return toIdentity(p, currentUser.isClinical());
    }

    @Override
    @Transactional
    public PatientResponseDTO updateDemographics(Long id, PatientRegistrationRequest r) {
        Patient p = load(id);
        apply(p, r);
        audit.record("UPDATE", "PatientIdentity", id, id, null);
        return toIdentity(p, currentUser.isClinical());
    }

    @Override
    @Transactional
    public void updateClinical(Long id, PatientDtos.UpdateClinicalRequest r) {
        Patient p = load(id);
        List<String> changed = new ArrayList<>();
        if (r.diagnosis() != null) { p.setDiagnosis(r.diagnosis()); changed.add("diagnosis"); }
        if (r.diagnosisDetail() != null) { p.setDiagnosisDetail(r.diagnosisDetail()); changed.add("diagnosisDetail"); }
        if (r.cup() != null) { p.setCup(r.cup()); changed.add("cup"); }
        if (r.stage() != null) { p.setStage(r.stage().isBlank() ? null : r.stage()); changed.add("stage"); }
        if (r.carePhase() != null) { p.setCarePhase(r.carePhase()); changed.add("carePhase"); }
        if (r.currentStep() != null) { p.setCurrentStep(r.currentStep()); changed.add("currentStep"); }
        if (r.ecog() != null) { p.setEcog(r.ecog()); changed.add("ecog"); }
        if (r.allergies() != null) {
            if (r.allergies().isBlank()) {
                throw new BusinessRuleException("ALLERGIES_BLANK", "Record \"None known\" explicitly instead of a blank.", "allergies");
            }
            p.setAllergies(r.allergies().trim());
            changed.add("allergies");
        }
        audit.record("UPDATE", "PatientClinical", id, id, String.join(",", changed));
    }

    @Override
    @Transactional
    public void recordConfirmedPrimary(Long id, PatientDtos.ConfirmedPrimaryRequest r) {
        Patient p = load(id);
        p.setConfirmedPrimarySite(r.site());
        p.setConfirmedPrimaryMethod(r.method().toUpperCase(Locale.ROOT));
        p.setConfirmedPrimaryAt(r.confirmedOn() == null ? clock.instant() : r.confirmedOn().atStartOfDay(zone()).toInstant());
        audit.record("CONFIRM_PRIMARY", "Patient", id, id, r.site() + " by " + r.method());
    }

    // ------------------------------------------------------------------ helpers

    private void apply(Patient p, PatientRegistrationRequest r) {
        if (!BdReference.isDistrict(r.district())) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Choose a district from the list", "district");
        }
        Doctor lead = doctorRepository.findById(r.leadDoctorId())
                .filter(Doctor::isActive)
                .orElseThrow(() -> new BusinessRuleException("VALIDATION_FAILED", "Choose an active lead consultant", "leadDoctorId"));
        p.setFullName(r.fullName().trim());
        p.setNameBn(r.nameBn() == null || r.nameBn().isBlank() ? null : r.nameBn().trim());
        p.setDateOfBirth(r.dateOfBirth());
        p.setSex(r.sex());
        if (r.nid() != null && !r.nid().isBlank()) {
            p.setNid(r.nid().trim());
            p.setNidHash(nidCrypto.hash(r.nid()));
        }
        p.setBloodGroup(r.bloodGroup() == null ? "Unknown" : r.bloodGroup());
        p.setMobile(BdReference.normalizeMobile(r.mobile()));
        p.setDistrict(BdReference.canonicalDistrict(r.district()));
        p.setAddress(r.address());
        p.setEmergencyContactName(r.emergencyContactName().trim());
        p.setEmergencyContactPhone(BdReference.normalizeMobile(r.emergencyContactPhone()));
        p.setMessageLanguage(r.messageLanguage());
        p.setReferralReason(r.referralReason());
        p.setReferredBy(r.referredBy());
        p.setLeadDoctor(lead);
        p.setConsentCare(r.consentCare());
        p.setConsentResearch(r.consentResearch());
        p.setConsentSms(r.consentSms());
    }

    private PatientResponseDTO toIdentity(Patient p, boolean clinical) {
        String nid = p.getNid();
        return new PatientResponseDTO(p.getId(), p.getMrn(), p.getFullName(), p.getNameBn(), p.getDateOfBirth(),
                p.ageOn(today()), p.getSex().label(), nid == null ? null : Masking.lastFour(nid), p.getBloodGroup(),
                clinical ? p.getMobile() : Masking.lastFour(p.getMobile()), p.getDistrict(), p.getAddress(),
                p.getEmergencyContactName(),
                clinical ? p.getEmergencyContactPhone() : Masking.lastFour(p.getEmergencyContactPhone()),
                p.getMessageLanguage().name(), p.getReferralReason().label(), p.getReferredBy(),
                p.getLeadDoctor().getId(), p.getLeadDoctor().getFullName(), p.isConsentCare(), p.isConsentResearch(),
                p.isConsentSms(), p.getStatus(), p.getCreatedAt());
    }

    private Patient load(Long id) {
        return patientRepository.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }

    private static void add(Map<Long, Set<String>> hits, Map<Long, Patient> patients, Patient p, String why) {
        hits.computeIfAbsent(p.getId(), k -> new LinkedHashSet<>()).add(why);
        patients.put(p.getId(), p);
    }

    private static String matchWords(String code) {
        return switch (code) {
            case "MOBILE" -> "same mobile number";
            case "NAME_DOB" -> "same name and date of birth";
            default -> "same national ID";
        };
    }

    private ZoneId zone() {
        return clock.getZone();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
