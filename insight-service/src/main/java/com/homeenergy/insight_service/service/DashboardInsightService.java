package com.homeenergy.insight_service.service;

import com.homeenergy.insight_service.client.UsagesClient;
import com.homeenergy.insight_service.dto.DashboardInsightDto;
import com.homeenergy.insight_service.dto.DeviceDto;
import com.homeenergy.insight_service.dto.UsageDto;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class DashboardInsightService {

    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 30;

    private final UsagesClient usagesClient;
    private final ChatClient chatClient;

    public DashboardInsightService(UsagesClient usagesClient, ChatClient chatClient) {
        this.usagesClient = usagesClient;
        this.chatClient = chatClient;
    }

    public DashboardInsightDto getDashboard(Long userId, int days) {
        validateUserId(userId);

        int safeDays = Math.max(MIN_DAYS, Math.min(days, MAX_DAYS));
        UsageDto usage = usagesClient.getXDaysUsageForUser(userId, safeDays);
        List<DeviceDto> devices = sortedDevices(usage);
        double totalEnergyUsage = devices.stream()
                .map(DeviceDto::energyConsumed)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .sum();

        DeviceDto highestConsumingDevice = devices.isEmpty() ? null : devices.get(0);
        String context = usageContext(devices);

        String energyOverview = askModel(
                "Summarize this household energy data for the last %d days:\n%s\n\n"
                        + "Return a concise overview with total consumption, the highest-consuming device, "
                        + "and one useful observation. Use only the supplied data and simple English.",
                safeDays,
                context,
                "Energy overview is temporarily unavailable.");

        String savingTips = askModel(
                "Analyze this household energy data for the last %d days:\n%s\n\n"
                        + "Give 3 to 5 concise and practical energy-saving tips. Mention the highest-consuming "
                        + "device when supported by the data. Do not invent readings, prices, faults, or specifications. "
                        + "Use simple English and return only the recommendations.",
                safeDays,
                context,
                "Energy-saving suggestions are temporarily unavailable.");

        return new DashboardInsightDto(
                userId,
                safeDays,
                totalEnergyUsage,
                highestConsumingDevice,
                devices,
                energyOverview,
                savingTips);
    }

    private List<DeviceDto> sortedDevices(UsageDto usage) {
        if (usage == null || usage.device() == null) {
            return List.of();
        }

        return usage.device().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(
                        DeviceDto::energyConsumed,
                        Comparator.nullsFirst(Comparator.reverseOrder())))
                .toList();
    }

    private String usageContext(List<DeviceDto> devices) {
        if (devices.isEmpty()) {
            return "No device readings are available.";
        }

        return devices.stream()
                .map(device -> String.format(
                        Locale.ROOT,
                        "device=%s, type=%s, location=%s, energyConsumed=%.3f",
                        valueOrUnknown(device.name()),
                        valueOrUnknown(device.type()),
                        valueOrUnknown(device.location()),
                        device.energyConsumed() == null ? 0.0 : device.energyConsumed()))
                .collect(Collectors.joining("\n"));
    }

    private String askModel(String promptTemplate, int days, String context, String fallback) {
        try {
            String answer = chatClient.prompt()
                    .user(promptTemplate.formatted(days, context))
                    .call()
                    .content();
            return answer == null || answer.isBlank() ? fallback : answer.trim();
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private void validateUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be a positive number");
        }
    }

    private String valueOrUnknown(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
