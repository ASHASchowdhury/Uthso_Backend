package com.Digi_Med.Hospital.Management.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

/** All Utsho settings, bound from "utsho.*". Secrets come from the environment in production. */
@ConfigurationProperties(prefix = "utsho")
public record AppProperties(
        @DefaultValue("Asia/Dhaka") String zone,
        @DefaultValue("DigiMed Cancer Centre") String hospitalName,
        Jwt jwt,
        Crypto crypto,
        Cors cors,
        Inference inference,
        Assistant assistant,
        Sms sms,
        Storage storage,
        Cup cup,
        Jobs jobs) {

    public record Jwt(String secret, @DefaultValue("8h") Duration ttl, @DefaultValue("utsho") String issuer) { }

    public record Crypto(String nidKey) { }

    public record Cors(@DefaultValue("http://localhost:5173") List<String> allowedOrigins) { }

    public record Inference(@DefaultValue("http://localhost:8000") String baseUrl,
                            @DefaultValue("30s") Duration timeout) { }

    /** OpenAI-compatible chat endpoint hosted inside the hospital (e.g. vLLM / Ollama). */
    public record Assistant(@DefaultValue("http://localhost:11434/v1") String baseUrl,
                            @DefaultValue("llama3.1:8b-instruct") String model,
                            String apiKey,
                            @DefaultValue("20s") Duration timeout,
                            @DefaultValue("8") int maxSources) { }

    public record Sms(@DefaultValue("false") boolean enabled, @DefaultValue("DigiMed") String sender,
                      @DefaultValue("0 0 18 * * *") String reminderCron) { }

    public record Storage(@DefaultValue("./data/documents") String dir,
                          @DefaultValue("20971520") long maxBytes) { }

    public record Cup(List<String> ihcMarkers, List<String> genes, List<String> cnvs, List<String> fusions,
                      List<String> signatures, @DefaultValue("0.40") double lowConfidenceThreshold) { }

    public record Jobs(@DefaultValue("true") boolean enabled,
                       @DefaultValue("60m") Duration criticalEscalateAfter) { }
}
