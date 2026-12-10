package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.util.Json;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Loads guidelines/symptom-rules.json once and matches free-text symptoms against it. */
@Component
public class SymptomRules {

    public record Rule(String code, String level, List<List<String>> all, List<List<String>> any, String advice) { }

    public record RuleSet(String code, String title, String version, String status, List<Rule> rules) { }

    private final RuleSet ruleSet;

    public SymptomRules() {
        try (InputStream in = new ClassPathResource("guidelines/symptom-rules.json").getInputStream()) {
            this.ruleSet = Json.MAPPER.readValue(in, RuleSet.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load guidelines/symptom-rules.json", e);
        }
    }

    public RuleSet ruleSet() {
        return ruleSet;
    }

    public List<Rule> match(String symptoms) {
        String text = " " + symptoms.toLowerCase(Locale.ROOT) + " ";
        List<Rule> out = new ArrayList<>();
        for (Rule r : ruleSet.rules()) {
            boolean all = r.all() == null || r.all().stream().allMatch(group -> group.stream().anyMatch(text::contains));
            boolean any = r.any() == null || r.any().isEmpty() || r.any().stream().anyMatch(group -> group.stream().anyMatch(text::contains));
            if (all && any) {
                out.add(r);
            }
        }
        return out;
    }
}
