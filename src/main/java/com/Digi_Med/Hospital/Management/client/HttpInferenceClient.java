package com.Digi_Med.Hospital.Management.client;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.exception.InferenceUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

@Slf4j
@Component
public class HttpInferenceClient implements InferenceClient {

    private final RestClient restClient;

    public HttpInferenceClient(AppProperties props, RestClient.Builder builder) {
        Duration timeout = props.inference().timeout();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        this.restClient = builder.baseUrl(props.inference().baseUrl()).requestFactory(factory).build();
    }

    @Override
    public PredictResponse predict(PredictRequest request) {
        try {
            PredictResponse response = restClient.post().uri("/v1/predict")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(PredictResponse.class);
            if (response == null || response.probabilities() == null || response.probabilities().isEmpty()) {
                throw new IllegalStateException("Empty response from inference service");
            }
            return response;
        } catch (RestClientException | IllegalStateException e) {
            log.warn("Inference call failed: {}", e.getMessage());
            throw new InferenceUnavailableException(e);
        }
    }
}
