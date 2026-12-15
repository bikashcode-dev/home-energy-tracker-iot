package com.homeenergy.insight_service.dto;

import java.util.List;

public record DashboardInsightDto(
        Long userId,
        int days,
        double totalEnergyUsage,
        DeviceDto highestConsumingDevice,
        List<DeviceDto> deviceUsages,
        String energyOverview,
        String savingTips) {
}
