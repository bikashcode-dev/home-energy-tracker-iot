package com.homeenergy.usage_service.controller;

import com.homeenergy.usage_service.dto.UsageDto;
import com.homeenergy.usage_service.service.UsageService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// This controller is responsible for handling usage-related requests and providing usage data to clients.
// The UsageController class is annotated with @RestController, indicating that it is a RESTful web service controller. It is mapped to the base URL "/api/v1/usage" using the @RequestMapping annotation.
// This controller responsible for handling url calling form insight-service and providing usage data to clients.

@RestController
@RequestMapping("/api/v1/usage")
public class UsageController {

    private final UsageService usageService;

    public UsageController(UsageService usageService) {
        this.usageService = usageService;
    }

   @GetMapping("/{userId}")
    public ResponseEntity<UsageDto> getUserDeviceUsage(
            @PathVariable Long userId,
            @RequestParam(value = "days", defaultValue = "7") int days ) {

        UsageDto usage = usageService.getXDaysUsageForUser(userId, days);
        return ResponseEntity.ok(usage);
    }

}
