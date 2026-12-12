package com.homeenergy.insight_service.controller;

import com.homeenergy.insight_service.dto.InsightDto;
import com.homeenergy.insight_service.service.InsightService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController

@RequestMapping("/api/v1/insight")
public class InsightController {

    private final InsightService insightService;

    public InsightController(InsightService insightService) {
        this.insightService = insightService;
    }

    @GetMapping("/overview/{userId}")
    public ResponseEntity<InsightDto> getOverviewEnergyUsages(@PathVariable Long userId) {
        return ResponseEntity.ok(insightService.getOverviewEnergyUsages(userId));
    }

    @GetMapping("/saving-tips/{userId}")
    public ResponseEntity<InsightDto> getSavingTipsInsights(@PathVariable Long userId) {
        return ResponseEntity.ok(insightService.getSavingTipsInsights(userId));
    }


}
