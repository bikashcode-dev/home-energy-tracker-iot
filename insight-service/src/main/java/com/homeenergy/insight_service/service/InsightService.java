package com.homeenergy.insight_service.service;

import com.homeenergy.insight_service.client.UsagesClient;
import com.homeenergy.insight_service.dto.DeviceDto;
import com.homeenergy.insight_service.dto.InsightDto;
import com.homeenergy.insight_service.dto.UsageDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@Slf4j
public class InsightService {

    private final UsagesClient usagesClient;
    private final ChatClient chatClient;
    private final int daysForInsight;

    public InsightService(UsagesClient usagesClient,

                          ChatClient chatClient,
                          @Value("${number.of.days.for.insight:3}")
                          int daysForInsight) {

        this.usagesClient = usagesClient;
        this.chatClient = chatClient;
        this.daysForInsight = Math.clamp(daysForInsight, 1, 30);
    }

    public InsightDto getSavingTipsInsights(Long userId) {
        UsageDto usageDto = loadUsage(userId);
        double totalEnergyUsage = totalUsage(usageDto);
        String prompt = """
                Analyze this household energy data for the last %d days:
                %s

                Give 3 to 5 concise and practical energy-saving tips. Mention the highest-consuming
                device when supported by the data. Do not invent readings, prices, faults, or specifications.
                Use simple English and return only the recommendations.
                """.formatted(daysForInsight, usageContext(usageDto));
        String tips = askModel(prompt, "Energy-saving suggestions are temporarily unavailable.");
        log.info("Generated energy tips for user {} with total usage {}", userId, totalEnergyUsage);
        return InsightDto.builder()
                .userId(userId)
                .savingTipsInsights(tips)
                .energyOverview(null)
                .energyUsage(totalEnergyUsage)
                .build();
    }

    public InsightDto getOverviewEnergyUsages(Long userId) {
        UsageDto usageDto = loadUsage(userId);
        double totalEnergyUsage = totalUsage(usageDto);
        String prompt = """
                Summarize this household energy data for the last %d days:
                %s

                Return a concise overview containing total consumption, the highest-consuming device,
                and one useful observation. Use only the supplied data and simple English.
                """.formatted(daysForInsight, usageContext(usageDto));
        String overview = askModel(prompt, "Energy overview is temporarily unavailable.");
        return InsightDto.builder()
                .userId(userId)
                .savingTipsInsights(null)
                .energyOverview(overview)
                .energyUsage(totalEnergyUsage)
                .build();
    }

    private UsageDto loadUsage(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be a positive number");
        }
        UsageDto usage = usagesClient.getXDaysUsageForUser(userId, daysForInsight);
        if (usage == null) {
            throw new IllegalStateException("Usage service returned no data");
        }
        return usage;
    }

    private double totalUsage(UsageDto usage) {
        if (usage.device() == null) {
            return 0.0;
        }
        return usage.device().stream()
                .filter(Objects::nonNull)
                .map(DeviceDto::energyConsumed)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .sum();
    }

    private String usageContext(UsageDto usage) {
        if (usage.device() == null || usage.device().isEmpty()) {
            return "No device readings are available.";
        }
        return usage.device().stream()
                .filter(Objects::nonNull)
                .map(device -> String.format(Locale.ROOT,
                        "device=%s, type=%s, location=%s, energyConsumed=%.3f",
                        valueOrUnknown(device.name()), valueOrUnknown(device.type()),
                        valueOrUnknown(device.location()),
                        device.energyConsumed() == null ? 0.0 : device.energyConsumed()))
                .collect(Collectors.joining("\n"));
    }

    private String askModel(String prompt, String fallback) {
        try {
            String answer = chatClient.prompt().user(prompt).call().content();
            return answer == null || answer.isBlank() ? fallback : answer.trim();
        } catch (RuntimeException exception) {
            log.warn("Local Ollama model call failed: {}", exception.getMessage());
            return fallback;
        }
    }

    private String valueOrUnknown(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
