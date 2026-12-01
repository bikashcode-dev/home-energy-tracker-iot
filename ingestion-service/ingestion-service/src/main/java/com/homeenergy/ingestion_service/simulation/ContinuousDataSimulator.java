package com.homeenergy.ingestion_service.simulation;

import com.homeenergy.ingestion_service.dto.EnergyUsagesDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
@ConditionalOnProperty(name = "simulation.mode", havingValue = "continuous", matchIfMissing = true)
public class ContinuousDataSimulator implements CommandLineRunner {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${simulation.request-per-interval}")
    private int requestPerInterval;

    @Value("${simulation.endpoint}")
    private String ingestionEndPoint;

    @Value("${device.service.url}")
    private String deviceServiceUrl;

    @Override
    public void run(String... args) {
        log.info("ContinuousDataSimulator started");
    }

    @Scheduled(fixedRateString = "${simulation.interval-ms}")
    public void sendMockData() {
        List<Long> activeDeviceIds = fetchActiveDeviceIds();
        if (activeDeviceIds.isEmpty()) {
            log.warn("No active devices found in device-service. Skipping simulation cycle.");
            return;
        }

        for (int i = 0; i < requestPerInterval; i++) {
            Long randomDeviceId = activeDeviceIds.get(ThreadLocalRandom.current().nextInt(activeDeviceIds.size()));
            double randomEnergy = Math.round(ThreadLocalRandom.current().nextDouble(0.0, 10.0) * 100.0) / 100.0;

            EnergyUsagesDto dto = EnergyUsagesDto.builder()
                    .deviceId(randomDeviceId)
                    .energyConsumption(randomEnergy)
                    .timestamp(Instant.now())
                    .build();

            try {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                HttpEntity<EnergyUsagesDto> request = new HttpEntity<>(dto, headers);
                restTemplate.postForEntity(ingestionEndPoint, request, Void.class);
                log.info("Mock Data sent to ingestion: {}", dto);
            } catch (Exception e) {
                log.error("Failed to send Data: {}", e.getMessage());
            }
        }
    }

    private List<Long> fetchActiveDeviceIds() {
        try {
            ResponseEntity<List<Long>> response = restTemplate.exchange(
                    deviceServiceUrl + "/ids",
                    HttpMethod.GET,
                    null,
                    new ParameterizedTypeReference<>() {}
            );
            return response.getBody() != null ? response.getBody() : Collections.emptyList();
        } catch (Exception e) {
            log.error("Failed to fetch active device IDs from device-service: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
}