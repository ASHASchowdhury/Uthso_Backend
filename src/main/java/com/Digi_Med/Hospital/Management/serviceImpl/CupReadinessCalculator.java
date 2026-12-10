package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.models.IhcStatus;
import com.Digi_Med.Hospital.Management.models.ImagingReport;
import com.Digi_Med.Hospital.Management.models.NgsReport;
import com.Digi_Med.Hospital.Management.models.PathologyReport;
import com.Digi_Med.Hospital.Management.repository.ImagingReportRepository;
import com.Digi_Med.Hospital.Management.repository.NgsReportRepository;
import com.Digi_Med.Hospital.Management.repository.PathologyReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * "Ready for CUP AI": pathology and at least one IHC marker are required; PET-CT helps; NGS is optional
 * (without it the model runs Stage 1 only).
 */
@Component
@RequiredArgsConstructor
public class CupReadinessCalculator {

    private final PathologyReportRepository pathologyRepository;
    private final ImagingReportRepository imagingRepository;
    private final NgsReportRepository ngsRepository;
    private final AppProperties props;

    public Optional<PathologyReport> latestPathology(Long patientId) {
        return pathologyRepository.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .filter(r -> !r.isEnteredInError()).findFirst();
    }

    public Optional<ImagingReport> latestPetCt(Long patientId) {
        return imagingRepository.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .filter(r -> !r.isEnteredInError() && r.getModality() == ImagingReport.Modality.PET_CT).findFirst();
    }

    public Optional<NgsReport> latestNgs(Long patientId) {
        return ngsRepository.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .filter(r -> !r.isEnteredInError()).findFirst();
    }

    public RecordDtos.CupReadiness compute(Long patientId) {
        Optional<PathologyReport> path = latestPathology(patientId);
        Optional<ImagingReport> pet = latestPetCt(patientId);
        Optional<NgsReport> ngs = latestNgs(patientId);
        int total = props.cup().ihcMarkers().size();
        long tested = path.map(p -> p.getIhcResults().stream().filter(i -> i.getResult() != IhcStatus.NOT_TESTED).count()).orElse(0L);

        var pathologyItem = new RecordDtos.ReadinessItem("Pathology", path.isPresent(),
                path.map(PathologyReport::getTitle).orElse("Missing"), path.map(Sources::of).orElse(null));
        var ihcItem = new RecordDtos.ReadinessItem("IHC", tested > 0, tested + " of " + total,
                path.map(Sources::of).orElse(null));
        var petItem = new RecordDtos.ReadinessItem("PET-CT", pet.isPresent(),
                pet.map(ImagingReport::getTitle).orElse("Missing"), pet.map(Sources::of).orElse(null));
        var ngsItem = new RecordDtos.ReadinessItem("NGS", ngs.isPresent(),
                ngs.map(n -> "NGS panel").orElse("Not in yet"), ngs.map(Sources::of).orElse(null));

        boolean canRun = path.isPresent() && tested > 0;
        int stage = ngs.isPresent() ? 2 : 1;
        String note;
        String focus = null;
        if (!path.isPresent()) {
            note = "Pathology report missing. Add it before the AI can run.";
            focus = "pathology";
        } else if (tested == 0) {
            note = "No IHC markers recorded. Add them before the AI can run.";
            focus = "ihc";
        } else if (ngs.isEmpty()) {
            note = "Day-0 result, NGS not in yet. Stage 1 only; re-run when NGS arrives.";
        } else {
            note = "All inputs present. Stage 2 with NGS.";
        }
        return new RecordDtos.CupReadiness(pathologyItem, ihcItem, petItem, ngsItem, canRun, stage, note, focus);
    }

    /** Builds SourceRefs for record entities. */
    public static final class Sources {
        private Sources() {
        }

        public static SourceRef of(PathologyReport r) {
            return new SourceRef("PATHOLOGY", r.getId(), r.getTitle(), r.getReportedAt(), r.getPathologistName());
        }

        public static SourceRef of(ImagingReport r) {
            return new SourceRef("IMAGING", r.getId(), r.getTitle(), r.getReportedAt(), r.getAuthorName());
        }

        public static SourceRef of(NgsReport r) {
            return new SourceRef("NGS", r.getId(), "NGS panel" + (r.getLabName() == null ? "" : " · " + r.getLabName()),
                    r.getReportedAt(), r.getLabName());
        }
    }
}
