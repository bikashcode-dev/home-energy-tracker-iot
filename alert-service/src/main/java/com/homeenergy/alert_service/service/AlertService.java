package com.homeenergy.alert_service.service;

import com.homeenergy.kafka.event.AlertingEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
public class AlertService {

    private final EmailService emailService;
    private final double unitRateInr;
    private final DateTimeFormatter timeFormatter;

    public AlertService(
            EmailService emailService,
            @Value("${alert.unit-rate-inr:7.50}") double unitRateInr,
            @Value("${alert.timezone:Asia/Kolkata}") String timezone) {
        this.emailService = emailService;
        this.unitRateInr = unitRateInr;
        this.timeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a")
                .withZone(ZoneId.of(timezone));
    }

    @KafkaListener(topics = "${kafka.topic.alerts}", groupId = "${kafka.group.id}")
    public void sendUsageAlert(AlertingEvent event) {
        log.info("Processing usage alert for User ID: {}", event.userId());

        String userName = (event.userName() != null && !event.userName().isBlank())
                ? event.userName()
                : "User #" + event.userId();

        String address = (event.maskedAddress() != null && !event.maskedAddress().isBlank())
                ? event.maskedAddress()
                : "Registered Property";

        String eventSummary = (event.message() != null && !event.message().isBlank())
                ? event.message()
                : "Energy consumption threshold exceeded";

        double consumed = event.energyConsumed();
        double limit = event.threshold();
        double excess = Math.max(0, consumed - limit);
        double extraCostInr = excess * unitRateInr;

        Instant eventTime = event.timestamp() != null ? event.timestamp() : Instant.now();
        String formattedTime = timeFormatter.format(eventTime);

        String deviceLines = buildDeviceLines(event.deviceBreakdown(), consumed);
        String topDeviceInsight = buildTopDeviceInsight(event.deviceBreakdown(), consumed);

        String subject = String.format("Energy Alert: %.2f kWh used at %s", consumed, address);

        String body = String.format("""
                Hi %s,

                %s at your property. Here are the event details:

                ACCOUNT & LOCATION
                • Name     : %s
                • Address  : %s
                • Time     : %s

                USAGE SUMMARY
                • Consumed : %.2f kWh
                • Limit    : %.2f kWh
                • Exceeded : +%.2f kWh (Est. ₹%.2f extra)

                DEVICE BREAKDOWN
                %s

                INSIGHT
                %s

                - Home Energy Tracker
                """,
                userName,
                eventSummary,
                userName,
                address,
                formattedTime,
                consumed,
                limit,
                excess,
                extraCostInr,
                deviceLines,
                topDeviceInsight
        );

        emailService.sendEmail(event.email(), subject, body, event.userId());
    }

    private String buildDeviceLines(List<AlertingEvent.DeviceBreakdown> devices, double totalConsumed) {
        if (devices == null || devices.isEmpty()) {
            return "• Device-level breakdown unavailable for this cycle.";
        }

        StringBuilder sb = new StringBuilder();
        for (AlertingEvent.DeviceBreakdown d : devices) {
            double share = totalConsumed > 0 ? (d.energyConsumed() / totalConsumed) * 100 : 0;
            sb.append(String.format("• %s (%s) — %.2f kWh (%.1f%%)%n",
                    d.name(), d.location(), d.energyConsumed(), share));
        }
        return sb.toString().trim();
    }

    private String buildTopDeviceInsight(List<AlertingEvent.DeviceBreakdown> devices, double totalConsumed) {
        if (devices == null || devices.isEmpty() || totalConsumed <= 0) {
            return "Consider checking idle appliances to keep consumption within your configured limit.";
        }

        AlertingEvent.DeviceBreakdown top = devices.get(0);
        double share = (top.energyConsumed() / totalConsumed) * 100;
        return String.format("%s (%s) is your highest load right now, accounting for %.0f%% of total usage.",
                top.name(), top.location(), share);
    }
}