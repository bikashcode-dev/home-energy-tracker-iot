package com.homeenergy.insight_service.dto;

import lombok.Builder;

@Builder
public record InsightDto(
        Long  userId,
        String savingTipsInsights,
        String energyOverview,
        Double energyUsage
) {
}
