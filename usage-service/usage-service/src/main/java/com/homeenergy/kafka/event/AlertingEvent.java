package com.homeenergy.kafka.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public record AlertingEvent(
        Long userId,
        String userName,
        String email,
        String maskedAddress,
        String message,
        double threshold,
        double energyConsumed,
        List<DeviceBreakdown> deviceBreakdown,
        Instant timestamp
) {
    @Builder
    public record DeviceBreakdown(
            String name,
            String location,
            double energyConsumed
    ) {}
}