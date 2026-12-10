package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.util.BdReference;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lists the forms use: districts, blood groups, visit types, sites, panel items. No patient data. */
@RestController
@RequestMapping("/api/reference")
@RequiredArgsConstructor
@Tag(name = "Reference data")
public class ReferenceController {

    private final AppProperties props;

    public record Option(String value, String label) { }

    @GetMapping
    public Map<String, Object> all() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("districts", BdReference.DISTRICTS);
        out.put("bloodGroups", BdReference.BLOOD_GROUPS);
        out.put("mobilePattern", BdReference.MOBILE_REGEX);
        out.put("sexes", Arrays.stream(Sex.values()).map(s -> new Option(s.name(), s.label())).toList());
        out.put("visitTypes", Arrays.stream(Appointment.VisitType.values())
                .map(v -> new Option(v.name(), v.label() + " (" + v.minutes() + " min)")).toList());
        out.put("appointmentStatuses", Arrays.stream(Appointment.Status.values()).map(s -> new Option(s.name(), s.label())).toList());
        out.put("scheduleBlockTypes", Arrays.stream(ScheduleBlock.Type.values()).map(t -> new Option(t.name(), t.label())).toList());
        out.put("cancerSites", Arrays.stream(CancerSite.values()).map(s -> new Option(s.name(), s.label())).toList());
        out.put("boardPlans", Arrays.stream(BoardCase.Plan.values()).map(p -> new Option(p.name(), p.label())).toList());
        out.put("backgroundSections", Arrays.stream(BackgroundEntry.Section.values()).map(s -> new Option(s.name(), s.label())).toList());
        out.put("documentTypes", Arrays.stream(PatientDocument.Type.values()).map(Enum::name).toList());
        out.put("timeZone", props.zone());
        AppProperties.Cup cup = props.cup();
        out.put("cupPanel", Map.of("ihcMarkers", cup.ihcMarkers(), "genes", cup.genes(), "cnvs", cup.cnvs(),
                "fusions", cup.fusions(), "signatures", cup.signatures()));
        return out;
    }

    @GetMapping("/districts")
    public List<String> districts() {
        return BdReference.DISTRICTS;
    }
}
