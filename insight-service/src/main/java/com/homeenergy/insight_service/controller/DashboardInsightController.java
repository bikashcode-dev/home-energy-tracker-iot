package com.homeenergy.insight_service.controller;

import com.homeenergy.insight_service.dto.DashboardInsightDto;
import com.homeenergy.insight_service.service.DashboardInsightService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/insight")
public class DashboardInsightController {

    private final DashboardInsightService dashboardInsightService;

    public DashboardInsightController(DashboardInsightService dashboardInsightService) {
        this.dashboardInsightService = dashboardInsightService;
    }

    @GetMapping("/dashboard/{userId}")
    public ResponseEntity<DashboardInsightDto> getDashboard(
            @PathVariable Long userId,
            @RequestParam(value = "days", defaultValue = "7") int days) {

        return ResponseEntity.ok(dashboardInsightService.getDashboard(userId, days));
    }
}
