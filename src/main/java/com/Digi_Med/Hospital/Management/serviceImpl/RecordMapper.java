package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.models.*;

import java.util.List;

/** Entity -> view mapping for record entities (pure functions). */
final class RecordMapper {

    private RecordMapper() {
    }

    static String flagLetter(LabResult l) {
        return l.getFlag() == LabResult.Flag.NORMAL ? null : l.getFlag().name();
    }

    static String range(LabResult l) {
        if (l.getRangeText() != null) {
            return l.getRangeText();
        }
        if (l.getRangeLow() != null && l.getRangeHigh() != null) {
            return trim(l.getRangeLow()) + "-" + trim(l.getRangeHigh());
        }
        if (l.getRangeHigh() != null) {
            return "< " + trim(l.getRangeHigh());
        }
        if (l.getRangeLow() != null) {
            return "> " + trim(l.getRangeLow());
        }
        return null;
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    static SourceRef source(LabResult l) {
        return new SourceRef("LAB", l.getId(), l.getTestName(), l.getReportedAt(), l.getSource());
    }

    static SourceRef source(Note n) {
        return new SourceRef("NOTE", n.getId(), n.getTitle(), n.getSignedAt() != null ? n.getSignedAt() : n.getCreatedAt(),
                n.getAuthor().getFullName());
    }

    static String name(User u) {
        return u == null ? null : u.getFullName();
    }

    static RecordDtos.LabView lab(LabResult l) {
        return new RecordDtos.LabView(l.getId(), l.getTestName(), l.getPanel(), l.getValueText(), l.getUnit(), flagLetter(l),
                l.isCritical(), range(l), l.getReportedAt(), l.getSource(), l.isReviewed(), name(l.getReviewedBy()),
                l.getAcknowledgedAt(), name(l.getAcknowledgedBy()), l.isEnteredInError(), l.getErrorReason());
    }

    static RecordDtos.KeyResult key(LabResult l) {
        return new RecordDtos.KeyResult(l.getId(), l.getTestName(), l.getValueText(), l.getUnit(), flagLetter(l),
                l.isCritical(), range(l), l.getReportedAt(), source(l));
    }

    static RecordDtos.NoteView note(Note n) {
        return new RecordDtos.NoteView(n.getId(), n.getSignedAt() != null ? n.getSignedAt() : n.getCreatedAt(),
                n.getAuthor().getFullName(), n.getAuthorSpecialty(), n.getTitle(), n.getText(), n.getType().name(),
                n.getStatus().name(), n.getOrigin().name(), n.isEnteredInError(), n.getErrorReason());
    }

    static RecordDtos.MedicationView med(Medication m) {
        return new RecordDtos.MedicationView(m.getId(), m.getName(), m.getDose(), m.getFrequency(), m.getRoute(), m.isActive());
    }

    static RecordDtos.ProblemView problem(Problem p, List<Medication> meds) {
        return new RecordDtos.ProblemView(p.getId(), p.getName(), p.isActive(), meds.stream()
                .filter(m -> m.getProblem() != null && m.getProblem().getId().equals(p.getId()))
                .map(RecordMapper::med).toList());
    }

    static RecordDtos.ImagingView imaging(ImagingReport r) {
        return new RecordDtos.ImagingView(r.getId(), r.getModality().name(), r.getTitle(), r.getReportText(), r.getImpression(),
                r.getAuthorName(), r.getReportedAt(), r.getSource(), r.isOutsideReport(), r.isReviewed(),
                name(r.getReviewedBy()), r.isEnteredInError(), r.getErrorReason());
    }

    static RecordDtos.PathologyView pathology(PathologyReport r) {
        return new RecordDtos.PathologyView(r.getId(), r.getTitle(), r.getSpecimen(), r.getDiagnosisText(), r.getReportText(),
                r.getPathologistName(), r.getReportedAt(), r.getSource(),
                r.getIhcResults().stream().map(i -> new RecordDtos.IhcView(i.getMarker(), i.getResult())).toList(),
                r.isReviewed(), name(r.getReviewedBy()), r.isEnteredInError(), r.getErrorReason());
    }

    static RecordDtos.NgsView ngs(NgsReport r) {
        return new RecordDtos.NgsView(r.getId(), r.getLabName(), r.getGenes(), r.getCnvs(), r.getFusions(), r.getTmb(),
                r.getMsi() == null ? null : r.getMsi().name(), r.getSignatures(), r.getReportedAt(), r.getSource(),
                r.getDocumentId(), r.isReviewed(), name(r.getReviewedBy()), r.isEnteredInError());
    }

    static RecordDtos.OrderView order(ClinicalOrder o) {
        return new RecordDtos.OrderView(o.getId(), o.getTest(), o.getUrgency().name(), o.getReason(), o.getStatus().name(),
                o.getOrderedBy().getFullName(), o.getCreatedAt());
    }

    static RecordDtos.VitalsView vitals(VitalSign v) {
        return new RecordDtos.VitalsView(v.getId(), v.getRecordedAt(), v.getRecordedBy().getFullName(), v.getSystolic(),
                v.getDiastolic(), v.getPulse(), v.getRespiratoryRate(), v.getTemperatureC(), v.getSpo2(), v.getWeightKg());
    }

    static RecordDtos.DocumentView document(PatientDocument d) {
        return new RecordDtos.DocumentView(d.getId(), d.getType().name(), d.getTitle(), d.getFileName(), d.getContentType(),
                d.getSizeBytes(), d.getSource(), d.getDocumentDate(), d.isUploadedAtRegistration(),
                d.getUploadedBy().getFullName(), d.getCreatedAt(), d.isEnteredInError());
    }
}
