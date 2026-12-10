package com.Digi_Med.Hospital.Management.client;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.exception.AssistantUnavailableException;
import com.Digi_Med.Hospital.Management.exception.InferenceUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The real HTTP clients against a local stand-in server: request shape, response parsing, timeouts and errors.
 * This pins the wire contract the FastAPI model service and the on-premises language model must follow.
 */
class ModelClientsContractTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String response = "{}";
    private volatile long delayMs = 0;
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastPath.set(ex.getRequestURI().getPath());
            lastAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] out = response.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private AppProperties props(Duration timeout, String apiKey) {
        return new AppProperties("Asia/Dhaka", "Test", null, null, null,
                new AppProperties.Inference(baseUrl, timeout),
                new AppProperties.Assistant(baseUrl + "/v1", "local-model", apiKey, timeout, 8),
                null, null, null, null);
    }

    @Test
    void inferenceSendsSnakeCaseToV1PredictAndParsesTheResponse() throws Exception {
        response = """
                {"model_version":"v0.2","probabilities":{"LUNG":0.7,"BREAST":0.3},
                 "model1":{"probabilities":{"LUNG":0.6,"BREAST":0.4},"weight":0.5},
                 "model2":{"probabilities":{"LUNG":0.8,"BREAST":0.2},"weight":0.5},
                 "site_set":["LUNG"],"demo":false,"latency_ms":42}""";
        HttpInferenceClient client = new HttpInferenceClient(props(Duration.ofSeconds(5), null), RestClient.builder());
        InferenceClient.PredictResponse r = client.predict(new InferenceClient.PredictRequest(2, "F", 55, "masked text",
                Map.of("CK7", "POS"), List.of("EGFR"), List.of(), List.of(), 4.0, "MSS", List.of("SBS4"), List.of("LUNG", "BREAST")));

        assertThat(lastPath.get()).isEqualTo("/v1/predict");
        JsonNode sent = json.readTree(lastBody.get());
        assertThat(sent.has("allowed_sites")).isTrue();
        assertThat(sent.get("stage").asInt()).isEqualTo(2);
        assertThat(sent.get("ihc").get("CK7").asText()).isEqualTo("POS");
        assertThat(r.modelVersion()).isEqualTo("v0.2");
        assertThat(r.probabilities()).containsEntry("LUNG", 0.7);
        assertThat(r.model2().weight()).isEqualTo(0.5);
        assertThat(r.siteSet()).containsExactly("LUNG");
        assertThat(r.demo()).isFalse();
        assertThat(r.latencyMs()).isEqualTo(42L);
    }

    @Test
    void inferenceTimeoutBecomesAiUnavailable() {
        delayMs = 2500;
        HttpInferenceClient client = new HttpInferenceClient(props(Duration.ofSeconds(1), null), RestClient.builder());
        assertThatThrownBy(() -> client.predict(new InferenceClient.PredictRequest(1, "M", 60, "t", Map.of(), List.of(), List.of(),
                List.of(), null, null, List.of(), List.of("LUNG"))))
                .isInstanceOf(InferenceUnavailableException.class).hasMessage("AI is unavailable, try again");
    }

    @Test
    void inferenceServerErrorOrEmptyAnswerBecomesAiUnavailable() {
        HttpInferenceClient client = new HttpInferenceClient(props(Duration.ofSeconds(5), null), RestClient.builder());
        InferenceClient.PredictRequest req = new InferenceClient.PredictRequest(1, "M", 60, "t", Map.of(), List.of(), List.of(),
                List.of(), null, null, List.of(), List.of("LUNG"));
        status = 500;
        response = "{\"detail\":\"boom\"}";
        assertThatThrownBy(() -> client.predict(req)).isInstanceOf(InferenceUnavailableException.class);
        status = 200;
        response = "{\"model_version\":\"v1\",\"probabilities\":{}}";
        assertThatThrownBy(() -> client.predict(req)).isInstanceOf(InferenceUnavailableException.class);
    }

    @Test
    void languageModelUsesOpenAiChatFormatWithTemperatureZero() throws Exception {
        response = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Potassium is 6.6 [1].\"}}]}";
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(props(Duration.ofSeconds(5), "secret-key"), RestClient.builder());
        String answer = client.complete("system rules", "Sources: ... Question: potassium?");
        assertThat(answer).isEqualTo("Potassium is 6.6 [1].");
        assertThat(lastPath.get()).isEqualTo("/v1/chat/completions");
        assertThat(lastAuth.get()).isEqualTo("Bearer secret-key");
        JsonNode sent = json.readTree(lastBody.get());
        assertThat(sent.get("model").asText()).isEqualTo("local-model");
        assertThat(sent.get("temperature").asDouble()).isZero();
        assertThat(sent.get("stream").asBoolean()).isFalse();
        assertThat(sent.get("messages").get(0).get("role").asText()).isEqualTo("system");
        assertThat(sent.get("messages").get(1).get("content").asText()).contains("potassium");
    }

    @Test
    void languageModelFailureBecomesAssistantUnavailable() {
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(props(Duration.ofSeconds(1), null), RestClient.builder());
        status = 503;
        assertThatThrownBy(() -> client.complete("s", "u")).isInstanceOf(AssistantUnavailableException.class);
        status = 200;
        response = "{\"choices\":[]}";
        assertThatThrownBy(() -> client.complete("s", "u")).isInstanceOf(AssistantUnavailableException.class);
        assertThat(lastAuth.get()).isNull();
    }
}
