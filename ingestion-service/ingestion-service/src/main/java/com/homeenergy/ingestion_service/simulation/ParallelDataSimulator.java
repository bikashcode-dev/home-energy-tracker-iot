package com.homeenergy.ingestion_service.simulation;

import com.homeenergy.ingestion_service.dto.EnergyUsagesDto;
import jakarta.annotation.PreDestroy;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;

@Slf4j
@Component
@ConditionalOnProperty(name = "simulation.mode", havingValue = "parallel")
public class ParallelDataSimulator implements CommandLineRunner {

    private final RestTemplate restTemplate = new RestTemplate();
    private final ExecutorService executorService = Executors.newCachedThreadPool();

    @Value("${simulation.parallel-threads}")
    private int parallelThreads;

    @Value("${simulation.request-per-interval}")
    private int requestPerInterval;

    @Value("${simulation.endpoint}")
    private String ingestionEndpoint;

    @Value("${device.service.url}")
    private String deviceServiceUrl;

    @Override
    public void run(String... args) {
        log.info("ParallelDataSimulator started");
        ((ThreadPoolExecutor) executorService).setCorePoolSize(parallelThreads);
    }

    @Scheduled(fixedRateString = "${simulation.interval-ms}")
    public void sendMockData() {
        List<Long> activeDeviceIds = fetchActiveDeviceIds();
        if (activeDeviceIds.isEmpty()) {
            log.warn("No active devices found in device-service. Skipping parallel simulation cycle.");
            return;
        }

        int batchSize = requestPerInterval / parallelThreads;
        int remainder = requestPerInterval % parallelThreads;

        for (int i = 0; i < parallelThreads; i++) {
            int requestsForThread = batchSize + (i < remainder ? 1 : 0);

            executorService.submit(() -> {
                for (int j = 0; j < requestsForThread; j++) {
                    Long randomDeviceId = activeDeviceIds.get(ThreadLocalRandom.current().nextInt(activeDeviceIds.size()));
                    double randomEnergy = Math.round(ThreadLocalRandom.current().nextDouble(0.0, 2.0) * 100.0) / 100.0;

                    EnergyUsagesDto dto = EnergyUsagesDto.builder()
                            .deviceId(randomDeviceId)
                            .energyConsumption(randomEnergy)
                            .timestamp(Instant.now())
                            .build();
                    try {
                        HttpHeaders headers = new HttpHeaders();
                        headers.setContentType(MediaType.APPLICATION_JSON);
                        HttpEntity<EnergyUsagesDto> request = new HttpEntity<>(dto, headers);
                        restTemplate.postForEntity(ingestionEndpoint, request, Void.class);
                        log.info("Sending mock data to ingestion service: {}", dto);
                    } catch (Exception e) {
                        log.error("Failed to send parallel mock data: {}", e.getMessage());
                    }
                }
            });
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

    @PreDestroy
    public void shutDown() {
        executorService.shutdown();
        log.info("ParallelDataSimulator stopped");
    }

}