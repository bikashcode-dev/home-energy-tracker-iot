package com.homeenergy.insight_service.client;

import com.homeenergy.insight_service.dto.UsageDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

@Slf4j
@Component
public class UsagesClient {

    private final RestClient restClient;

    public UsagesClient(
            @Value("${usage.service.url}") String baseUrl,
            @Value("${usage.service.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${usage.service.read-timeout-ms:5000}") int readTimeoutMs) {

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public UsageDto getXDaysUsageForUser(Long userId, int days) {
        log.debug("Fetching {} days usage data for userId={}", days, userId);

        try {
            return restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/{userId}")
                            .queryParam("days", days)
                            .build(userId))
                    .retrieve()
                    .onStatus(status -> status == HttpStatus.NOT_FOUND, (request, response) -> {
                        log.warn("No usage record found for userId={}", userId);
                        throw new IllegalArgumentException("Usage data not found for userId: " + userId);
                    })
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        log.error("Client error from usage-service: status={}, userId={}", response.getStatusCode(), userId);
                        throw new IllegalStateException("Invalid request to usage-service: " + response.getStatusCode());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        log.error("Server error from usage-service: status={}, userId={}", response.getStatusCode(), userId);
                        throw new RuntimeException("usage-service is currently unavailable: " + response.getStatusCode());
                    })
                    .body(UsageDto.class);

        } catch (RestClientException ex) {
            log.error("Network/timeout failure while calling usage-service for userId={}: {}", userId, ex.getMessage());
            throw new RuntimeException("Unable to connect to usage-service", ex);
        }
    }
}