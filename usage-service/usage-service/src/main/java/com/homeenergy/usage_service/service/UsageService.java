package com.homeenergy.usage_service.service;

import com.homeenergy.kafka.event.AlertingEvent;
import com.homeenergy.kafka.event.EneragyUsageEvent;
import com.homeenergy.usage_service.client.DeviceClient;
import com.homeenergy.usage_service.client.UserClient;
import com.homeenergy.usage_service.dto.DeviceDto;
import com.homeenergy.usage_service.dto.UserDto;
import com.homeenergy.usage_service.model.DeviceEnergy;
import com.influxdb.client.InfluxDBClient;
import com.influxdb.client.domain.WritePrecision;
import com.influxdb.client.write.Point;
import com.influxdb.query.FluxRecord;
import com.influxdb.query.FluxTable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class UsageService {

    private static final String USAGE_TOPIC = "energy-usage-topic";
    private static final String ALERT_TOPIC = "energy-alerts";
    private static final String MEASUREMENT_NAME = "energy_usage";
    private static final String FIELD_ENERGY_CONSUMED = "energyConsumed";
    private static final String TAG_DEVICE_ID = "deviceId";
    private static final long AGGREGATION_WINDOW_SECONDS = 3600L;

    private final InfluxDBClient influxDBClient;
    private final DeviceClient deviceClient;
    private final UserClient userClient;
    private final KafkaTemplate<String, AlertingEvent> kafkaTemplate;

    @Value("${influx.bucket}")
    private String influxBucket;

    @Value("${influx.org}")
    private String influxOrg;

    public UsageService(
            InfluxDBClient influxDBClient,
            UserClient userClient,
            DeviceClient deviceClient,
            KafkaTemplate<String, AlertingEvent> kafkaTemplate) {
        this.influxDBClient = influxDBClient;
        this.deviceClient = deviceClient;
        this.userClient = userClient;
        this.kafkaTemplate = kafkaTemplate;
    }

    @KafkaListener(topics = USAGE_TOPIC, groupId = "usage-service")
    public void energyUsageEvent(EneragyUsageEvent energyUsageEvent) {
        log.info("Received energy usage event: {}", energyUsageEvent);
        Point point = Point.measurement(MEASUREMENT_NAME)
                .addTag(TAG_DEVICE_ID, String.valueOf(energyUsageEvent.deviceId()))
                .addField(FIELD_ENERGY_CONSUMED, energyUsageEvent.energyConsumed())
                .time(energyUsageEvent.timestamp(), WritePrecision.MS);

        influxDBClient.getWriteApiBlocking().writePoint(influxBucket, influxOrg, point);
    }

    @Scheduled(cron = "*/10 * * * * *")
    public void aggregateDeviceEnergyUsage() {
        final Instant now = Instant.now();
        final Instant windowStart = now.minusSeconds(AGGREGATION_WINDOW_SECONDS);

        List<FluxTable> tables = getFluxTables(windowStart, now);
        List<DeviceEnergy> deviceEnergies = extractDeviceEnergies(tables);

        if (deviceEnergies.isEmpty()) {
            return;
        }

        enrichWithDeviceDetails(deviceEnergies);
        deviceEnergies.removeIf(deviceEnergy -> deviceEnergy.getUserId() == null);

        if (deviceEnergies.isEmpty()) {
            return;
        }

        Map<Long, List<DeviceEnergy>> userDeviceEnergyMap = deviceEnergies.stream()
                .collect(Collectors.groupingBy(DeviceEnergy::getUserId));

        evaluateThresholdsAndNotify(userDeviceEnergyMap);
    }

    private List<DeviceEnergy> extractDeviceEnergies(List<FluxTable> tables) {
        List<DeviceEnergy> deviceEnergies = new ArrayList<>();
        for (FluxTable table : tables) {
            for (FluxRecord records : table.getRecords()) {
                String deviceIdStr = (String) records.getValueByKey(TAG_DEVICE_ID);
                if (deviceIdStr == null) {
                    continue;
                }

                double energyConsumed = records.getValueByKey("_value") instanceof Number num
                        ? num.doubleValue()
                        : 0.0;

                deviceEnergies.add(DeviceEnergy.builder()
                        .deviceId(Long.valueOf(deviceIdStr))
                        .energyConsumed(energyConsumed)
                        .build());
            }
        }
        return deviceEnergies;
    }

    private void enrichWithDeviceDetails(List<DeviceEnergy> deviceEnergies) {
        Map<Long, DeviceDto> deviceCache = new HashMap<>();

        for (DeviceEnergy deviceEnergy : deviceEnergies) {
            DeviceDto device = resolveDevice(deviceEnergy.getDeviceId(), deviceCache);
            if (device != null) {
                deviceEnergy.setUserId(device.userId());
                deviceEnergy.setDeviceName(device.name());
                deviceEnergy.setDeviceType(device.type());
                deviceEnergy.setLocation(device.location());
            }
        }
    }

    private DeviceDto resolveDevice(Long deviceId, Map<Long, DeviceDto> deviceCache) {
        if (deviceCache.containsKey(deviceId)) {
            return deviceCache.get(deviceId);
        }

        try {
            final DeviceDto deviceResponse = deviceClient.getDeviceById(deviceId);
            if (deviceResponse == null || deviceResponse.id() == null) {
                log.debug("Device with id {} not found", deviceId);
                return null;
            }
            deviceCache.put(deviceId, deviceResponse);
            return deviceResponse;
        } catch (Exception e) {
            log.warn("Failed to fetch device ID {}: {}", deviceId, e.getMessage());
            return null;
        }
    }

    private void evaluateThresholdsAndNotify(Map<Long, List<DeviceEnergy>> userDeviceEnergyMap) {
        for (Map.Entry<Long, List<DeviceEnergy>> entry : userDeviceEnergyMap.entrySet()) {
            Long userId = entry.getKey();
            List<DeviceEnergy> devices = entry.getValue();

            try {
                UserDto user = userClient.getUserById(userId);
                if (user == null || user.id() == null || !user.alerting() || user.energyAlertingThreshold() <= 0) {
                    log.debug("Skipping alert check for User ID {} (not found or alerting disabled)", userId);
                    continue;
                }

                double totalConsumption = devices.stream()
                        .mapToDouble(DeviceEnergy::getEnergyConsumed)
                        .sum();

                processUserThreshold(user, totalConsumption, devices);
            } catch (Exception e) {
                log.warn("Failed to fetch user ID {}: {}", userId, e.getMessage());
            }
        }
    }

    private void processUserThreshold(UserDto user, double totalConsumption, List<DeviceEnergy> devices) {
        double threshold = user.energyAlertingThreshold();
        Long userId = user.id();

        if (totalConsumption > threshold) {
            log.info("Threshold exceeded for User ID {} | Consumed: {}, Limit: {}",
                    userId, String.format("%.2f", totalConsumption), threshold);

            String fullName = buildFullName(user);
            String safeAddress = maskAddress(user.address());

            // Highest consuming device sabse upar dikhega
            List<AlertingEvent.DeviceBreakdown> breakdown = devices.stream()
                    .sorted(Comparator.comparingDouble(DeviceEnergy::getEnergyConsumed).reversed())
                    .map(d -> AlertingEvent.DeviceBreakdown.builder()
                            .name(d.getDeviceName() != null ? d.getDeviceName() : "Smart Device #" + d.getDeviceId())
                            .location(d.getLocation() != null ? d.getLocation() : "General")
                            .energyConsumed(roundTwoDecimals(d.getEnergyConsumed()))
                            .build())
                    .toList();

            final AlertingEvent alertingEvent = AlertingEvent.builder()
                    .userId(userId)
                    .userName(fullName)
                    .email(user.email())
                    .maskedAddress(safeAddress)
                    .message("Monthly/Hourly energy limit crossed")
                    .threshold(roundTwoDecimals(threshold))
                    .energyConsumed(roundTwoDecimals(totalConsumption))
                    .deviceBreakdown(breakdown)
                    .timestamp(Instant.now())
                    .build();

            kafkaTemplate.send(ALERT_TOPIC, String.valueOf(userId), alertingEvent)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to publish alert event for User ID {}: {}", userId, ex.getMessage());
                        }
                    });
        } else {
            log.debug("User ID {} within threshold: {}/{}", userId, totalConsumption, threshold);
        }
    }

    private String buildFullName(UserDto user) {
        String first = user.name() != null ? user.name().trim() : "";
        String last = user.surname() != null ? user.surname().trim() : "";
        String full = (first + " " + last).trim();
        return full.isEmpty() ? "Valued Customer" : full;
    }

    private String maskAddress(String address) {
        if (address == null || address.isBlank()) {
            return "Registered Property";
        }
        String[] parts = address.split(",");
        if (parts.length >= 2) {
            // House/Flat number hide karke sirf locality aur city dikhayein
            return parts[parts.length - 2].trim() + ", " + parts[parts.length - 1].trim();
        }
        return address.length() > 6 ? "****" + address.substring(address.length() - 6) : address;
    }

    private double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private List<FluxTable> getFluxTables(Instant windowStart, Instant now) {
        String fluxQuery = String.format("""
                from(bucket: "%s")
                  |> range(start: time(v: "%s"), stop: time(v: "%s"))
                  |> filter(fn: (r) => r["_measurement"] == "%s")
                  |> filter(fn: (r) => r["_field"] == "%s")
                  |> group(columns: ["%s"])
                  |> sum(column: "_value")
                """,
                influxBucket, windowStart, now, MEASUREMENT_NAME, FIELD_ENERGY_CONSUMED, TAG_DEVICE_ID);

        return influxDBClient.getQueryApi().query(fluxQuery, influxOrg);
    }
}