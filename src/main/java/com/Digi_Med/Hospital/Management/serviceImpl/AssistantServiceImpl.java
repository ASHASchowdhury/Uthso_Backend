package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.client.LanguageModelClient;
import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.AssistantDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AssistantService;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NoteService;
import com.Digi_Med.Hospital.Management.util.IdentifierTokenizer;
import com.Digi_Med.Hospital.Management.util.Json;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AssistantServiceImpl implements AssistantService {

    static final String NOT_FOUND = "Not found in the record.";
    static final String DISCLAIMER = "Ask Utsho suggests; the doctor decides. Check each source before acting.";
    private static final Pattern CITE = Pattern.compile("\\[(\\d{1,2})]");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final List<String> LEVELS = List.of("URGENT", "SOON", "ROUTINE");
    private static final Map<String, String> LEVEL_LABELS = Map.of("URGENT", "Urgent: assess today",
            "SOON", "Soon: assess within 24-48 hours", "ROUTINE", "Routine: review at next visit");

    static final String SYSTEM_PROMPT = """
            You are Ask Utsho, a clinical assistant for oncologists at a hospital in Bangladesh.
            Answer ONLY from the numbered sources provided. Put the source number in square brackets after every
            statement, for example [2]. Never use outside knowledge, never guess, and never give a diagnosis.
            If the sources do not answer the question, reply exactly: Not found in the record.
            Identifiers appear as tokens such as [PATIENT] or [MRN]; keep them as tokens.
            AI suggestions in the sources are not decisions unless a source says a doctor signed them; say so.
            Be brief: at most five sentences.""";

    private final PatientRepository patients;
    private final LabResultRepository labs;
    private final AppointmentRepository appointments;
    private final MedicationRepository medications;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final AssistantLogRepository logs;
    private final SymptomAnalysisRepository symptomAnalyses;
    private final UserRepository users;
    private final RecordRetriever retriever;
    private final SymptomRules symptomRules;
    private final LanguageModelClient llm;
    private final NoteService noteService;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final AppProperties props;
    private final PlatformTransactionManager txManager;
    private final Clock clock;

    // ------------------------------------------------------------------ brief

    @Override
    @Transactional
    public AssistantDtos.Brief brief(Long patientId) {
        Patient p = patient(patientId);
        List<AssistantDtos.BriefLine> lines = briefLines(p);
        saveLog(patientId, AssistantLog.Kind.BRIEF, null, render(lines), List.of(), lines.stream().map(AssistantDtos.BriefLine::source)
                .filter(Objects::nonNull).toList());
        audit.record("AI_BRIEF", "Patient", patientId, patientId, lines.size() + " lines");
        return new AssistantDtos.Brief(patientId, lines, clock.instant(), DISCLAIMER);
    }

    private List<AssistantDtos.BriefLine> briefLines(Patient p) {
        List<AssistantDtos.BriefLine> out = new ArrayList<>();
        Long id = p.getId();
        labs.findByPatientIdOrderByReportedAtDesc(id).stream()
                .filter(l -> l.isCritical() && l.getAcknowledgedAt() == null && !l.isEnteredInError())
                .forEach(l -> out.add(new AssistantDtos.BriefLine("Urgent", "Critical " + l.getTestName() + " " + l.getValueText()
                        + (l.getUnit() == null ? "" : " " + l.getUnit()) + " not yet acknowledged.", true, RecordMapper.source(l))));
        SourceRef patientSrc = new SourceRef("PATIENT", id, "Patient summary", p.getUpdatedAt(), null);
        out.add(new AssistantDtos.BriefLine("Diagnosis", (p.getDiagnosis() == null ? "Diagnosis not recorded" : p.getDiagnosis())
                + (p.getStage() == null ? "" : ", stage " + p.getStage()) + ". Care phase: "
                + p.getCarePhase().name().toLowerCase(Locale.ROOT).replace('_', '-') + ".", false, patientSrc));
        out.add(new AssistantDtos.BriefLine("Safety", "Allergies: " + (p.getAllergies() == null ? "not recorded" : p.getAllergies())
                + ". ECOG " + (p.getEcog() == null ? "not recorded" : p.getEcog()) + ".", p.getAllergies() == null, patientSrc));
        cupCases.findFirstByPatientIdOrderByCreatedAtDesc(id).ifPresent(c -> {
            Optional<CupPrediction> pred = predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId());
            Optional<ReviewDecision> dec = decisions.findActive(c.getId());
            String text = dec.map(d -> "CUP: signed decision " + (d.getSite() == null ? "refer to tumour board" : d.getSite().label())
                            + " (" + d.getSignedBy().getFullName() + ", " + DAY.format(d.getSignedAt().atZone(clock.getZone())) + ").")
                    .orElseGet(() -> pred.map(pr -> "CUP: AI suggestion " + pr.top().site().label() + " "
                                    + Math.round(pr.top().probability() * 100) + "% (" + pr.getModelVersion() + ", Stage " + pr.getStage()
                                    + "), not yet signed." + (c.isOutOfDate() ? " Inputs changed since: re-run." : ""))
                            .orElse("CUP: work-up in progress, AI not yet run."));
            SourceRef src = pred.map(pr -> new SourceRef("AI_RESULT", c.getId(), "CUP origin analysis " + pr.getModelVersion(),
                    pr.getCreatedAt(), null)).orElse(null);
            out.add(new AssistantDtos.BriefLine("CUP", text, dec.isEmpty() && pred.isPresent(), src));
        });
        Map<String, LabResult> latestAbnormal = new LinkedHashMap<>();
        labs.findByPatientIdOrderByReportedAtDesc(id).stream().filter(l -> !l.isEnteredInError())
                .forEach(l -> latestAbnormal.putIfAbsent(l.getTestName().toLowerCase(Locale.ROOT), l));
        latestAbnormal.values().stream().filter(l -> l.getFlag() != LabResult.Flag.NORMAL && !l.isCritical()).limit(3)
                .forEach(l -> out.add(new AssistantDtos.BriefLine("Results", l.getTestName() + " " + l.getValueText()
                        + (l.getUnit() == null ? "" : " " + l.getUnit()) + " (" + RecordMapper.flagLetter(l) + "), "
                        + DAY.format(l.getReportedAt().atZone(clock.getZone())) + ".", false, RecordMapper.source(l))));
        List<Medication> active = medications.findByPatientIdOrderByActiveDescCreatedAtAsc(id).stream().filter(Medication::isActive).toList();
        if (!active.isEmpty()) {
            out.add(new AssistantDtos.BriefLine("Medication", active.stream().map(m -> m.getName() + (m.getDose() == null ? "" : " " + m.getDose()))
                    .collect(Collectors.joining(", ")) + ".", false, new SourceRef("MEDICATION", null, "Medication list", null, null)));
        }
        Instant now = clock.instant();
        appointments.findForPatient(id).stream().filter(a -> a.getStatus() == Appointment.Status.BOOKED && a.getStartAt().isAfter(now))
                .findFirst().ifPresent(a -> out.add(new AssistantDtos.BriefLine("Next visit", a.getVisitType().label() + " with "
                        + a.getDoctor().getFullName() + " on " + DAY.format(a.getStartAt().atZone(clock.getZone())) + ".", false,
                        new SourceRef("APPOINTMENT", a.getId(), "Appointment " + a.getAppointmentNumber(), a.getStartAt(), null))));
        return out;
    }

    private static String render(List<AssistantDtos.BriefLine> lines) {
        return lines.stream().map(l -> l.category() + ": " + l.text()).collect(Collectors.joining("\n"));
    }

    // ------------------------------------------------------------------ ask

    private record Retrieval(List<RecordRetriever.Hit> hits, IdentifierTokenizer tokenizer) { }

    /** Not @Transactional: the language model call must not hold a database connection. */
    @Override
    public AssistantDtos.Answer ask(Long patientId, String question) {
        TransactionTemplate readTx = new TransactionTemplate(txManager);
        readTx.setReadOnly(true);
        Retrieval r = readTx.execute(s -> {
            Patient p = patient(patientId);
            List<RecordRetriever.Chunk> chunks = retriever.chunks(patientId);
            return new Retrieval(retriever.search(chunks, question, props.assistant().maxSources()), new IdentifierTokenizer(p));
        });
        List<RecordRetriever.Hit> hits = r.hits();
        String answerText;
        List<AssistantDtos.Citation> citations = new ArrayList<>();
        boolean found;
        if (hits.isEmpty()) {
            answerText = NOT_FOUND;
            found = false;
        } else {
            StringBuilder prompt = new StringBuilder("Sources:\n");
            for (int i = 0; i < hits.size(); i++) {
                RecordRetriever.Chunk c = hits.get(i).chunk();
                prompt.append('[').append(i + 1).append("] (").append(c.source().label())
                        .append(c.source().date() == null ? "" : ", " + DAY.format(c.source().date().atZone(clock.getZone())))
                        .append(") ").append(r.tokenizer().tokenize(c.text())).append('\n');
            }
            prompt.append("\nQuestion: ").append(r.tokenizer().tokenize(question));
            String raw = llm.complete(SYSTEM_PROMPT, prompt.toString()).strip();
            Set<Integer> cited = new LinkedHashSet<>();
            Matcher m = CITE.matcher(raw);
            while (m.find()) {
                int n = Integer.parseInt(m.group(1));
                if (n >= 1 && n <= hits.size()) {
                    cited.add(n);
                }
            }
            // an answer without a valid citation is not grounded in the record: do not show it
            if (raw.toLowerCase(Locale.ROOT).startsWith("not found in the record") || cited.isEmpty()) {
                answerText = NOT_FOUND;
                found = false;
            } else {
                answerText = r.tokenizer().detokenize(raw);
                found = true;
                for (int n : cited) {
                    RecordRetriever.Chunk c = hits.get(n - 1).chunk();
                    citations.add(new AssistantDtos.Citation(n, c.source(), excerpt(c.text())));
                }
            }
        }
        String finalText = answerText;
        boolean finalFound = found;
        TransactionTemplate tx = new TransactionTemplate(txManager);
        Long logId = tx.execute(s -> {
            Long id = saveLog(patientId, AssistantLog.Kind.ASK, question, finalText, citations,
                    hits.stream().map(h -> h.chunk().source()).toList());
            audit.record("AI_ASK", "AssistantLog", id, patientId, (finalFound ? "answered, " : "not found, ") + citations.size() + " citations");
            return id;
        });
        return new AssistantDtos.Answer(finalText, citations, found, DISCLAIMER, logId, clock.instant());
    }

    private static String excerpt(String text) {
        return text.length() <= 240 ? text : text.substring(0, 237) + "...";
    }

    // ------------------------------------------------------------------ symptom check

    @Override
    @Transactional
    public AssistantDtos.SymptomResult symptomCheck(Long patientId, String symptoms) {
        Patient p = patient(patientId);
        List<SymptomRules.Rule> matched = symptomRules.match(symptoms);
        String level = matched.stream().map(SymptomRules.Rule::level).min(Comparator.comparingInt(LEVELS::indexOf)).orElse("ROUTINE");
        List<String> advice = new ArrayList<>(matched.stream().sorted(Comparator.comparingInt(x -> LEVELS.indexOf(x.level())))
                .map(SymptomRules.Rule::advice).distinct().toList());
        if (matched.isEmpty()) {
            advice.add("No rule matched. Use clinical judgement; record the symptoms in a note.");
        }
        boolean unackCritical = labs.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .anyMatch(l -> l.isCritical() && l.getAcknowledgedAt() == null && !l.isEnteredInError());
        if (unackCritical) {
            advice.add(0, "This patient also has a critical result not yet acknowledged.");
        }
        SymptomRules.RuleSet rs = symptomRules.ruleSet();
        SourceRef guideline = new SourceRef("GUIDELINE", null, rs.title() + " v" + rs.version(), null, rs.status());
        List<AssistantDtos.Citation> citations = matched.stream()
                .map(m -> new AssistantDtos.Citation(matched.indexOf(m) + 1, guideline, m.code() + ": " + m.advice())).toList();

        SymptomAnalysis sa = new SymptomAnalysis();
        sa.setPatient(p);
        sa.setRequestedById(currentUser.id());
        sa.setSymptoms(symptoms.strip());
        sa.setAiSuggestions(String.join("\n", advice));
        sa.setRecommendedSpecialization("Oncology");
        sa.setSeverity(level);
        symptomAnalyses.save(sa);
        String disclaimer = "Rule-based suggestions, not a diagnosis. " + rs.status();
        saveLog(patientId, AssistantLog.Kind.SYMPTOM, symptoms, level + "\n" + String.join("\n", advice), citations, List.of(guideline));
        audit.record("AI_SYMPTOM_CHECK", "SymptomAnalysis", sa.getId(), patientId, level + " " +
                matched.stream().map(SymptomRules.Rule::code).collect(Collectors.joining(",")));
        return new AssistantDtos.SymptomResult(level, LEVEL_LABELS.get(level), advice,
                matched.stream().map(SymptomRules.Rule::code).toList(), citations, disclaimer, sa.getId());
    }

    // ------------------------------------------------------------------ draft note

    @Override
    @Transactional
    public AssistantDtos.DraftNoteResult draftNote(Long patientId) {
        Patient p = patient(patientId);
        List<AssistantDtos.BriefLine> lines = briefLines(p);
        String text = "Pre-visit summary (drafted with Ask Utsho; check against sources before signing)\n\n" + render(lines);
        Note n = noteService.writeDraft(p, users.getReferenceById(currentUser.id()), Note.Type.CLINIC_NOTE,
                NoteServiceImpl.ASSISTANT_DRAFT_TITLE, text);
        return new AssistantDtos.DraftNoteResult(n.getId(), n.getTitle(), n.getText(), false);
    }

    // ------------------------------------------------------------------ helpers

    private Long saveLog(Long patientId, AssistantLog.Kind kind, String question, String answer, List<AssistantDtos.Citation> citations,
                         List<SourceRef> sources) {
        AssistantLog log = new AssistantLog();
        log.setPatientId(patientId);
        log.setUserId(currentUser.id());
        log.setKind(kind);
        log.setQuestion(question == null ? null : cut(question, 5000));
        log.setAnswer(cut(answer, 20000));
        log.setCitations(cut(Json.write(citations), 10000));
        log.setSourcesUsed(cut(Json.write(sources), 20000));
        return logs.save(log).getId();
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }
}
