package com.Digi_Med.Hospital.Management.client;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.exception.AssistantUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

@Slf4j
@Component
public class OpenAiCompatibleClient implements LanguageModelClient {

    private final RestClient restClient;
    private final String model;

    public OpenAiCompatibleClient(AppProperties props, RestClient.Builder builder) {
        AppProperties.Assistant cfg = props.assistant();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(cfg.timeout());
        RestClient.Builder b = builder.clone().baseUrl(cfg.baseUrl()).requestFactory(factory);
        if (cfg.apiKey() != null && !cfg.apiKey().isBlank()) {
            b.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + cfg.apiKey());
        }
        this.restClient = b.build();
        this.model = cfg.model();
    }

    record Message(String role, String content) { }

    record ChatRequest(String model, List<Message> messages, double temperature, boolean stream) { }

    record Choice(Message message) { }

    record ChatResponse(List<Choice> choices) { }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        try {
            ChatResponse res = restClient.post().uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ChatRequest(model, List.of(new Message("system", systemPrompt), new Message("user", userPrompt)), 0.0, false))
                    .retrieve()
                    .body(ChatResponse.class);
            if (res == null || res.choices() == null || res.choices().isEmpty() || res.choices().get(0).message() == null) {
                throw new IllegalStateException("Empty response from language model");
            }
            return res.choices().get(0).message().content();
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Language model call failed: {}", e.getMessage());
            throw new AssistantUnavailableException(e);
        }
    }
}
