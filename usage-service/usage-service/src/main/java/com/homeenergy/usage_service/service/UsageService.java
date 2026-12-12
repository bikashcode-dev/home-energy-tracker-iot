package com.homeenergy.usage_service.service;

import com.homeenergy.kafka.event.AlertingEvent;
import com.homeenergy.kafka.event.EneragyUsageEvent;
import com.homeenergy.usage_service.client.DeviceClient;
import com.homeenergy.usage_service.client.UserClient;
import com.homeenergy.usage_service.dto.DeviceDto;
import com.homeenergy.usage_service.dto.UsageDto;
import com.homeenergy.usage_service.dto.UserDto;
import com.homeenergy.usage_service.model.Device;
import com.homeenergy.usage_service.model.DeviceEnergy;
import com.influxdb.client.InfluxDBClient;
import com.influxdb.client.QueryApi;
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
import java.util.*;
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
        //log.info("Received energy usage event: {}", energyUsageEvent);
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

            // Highest consuming device 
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
            //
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

   /* // This method is used to get the energy usage for a user for the last X days
    // It queries the InfluxDB for energy usage data and aggregates it by device
    // It returns a UserDto with the aggregated energy usage data
    // If no devices are found for the user, it returns a UserDto with the userId and name as "Unknown"
    // If there is an error querying the InfluxDB, it returns a UserDto with the userId and name as "Unknown"
    // The method also logs the process of getting the usage data for the user
    // The method uses the DeviceClient to get all devices for the user and then builds a flux query to get the energy usage data for those devices
    // The method then aggregates the energy usage data by device and returns a UserDto with the aggregated data
    // The method also handles any exceptions that may occur during the process and logs them accordingly/
    // This method is called a need Insight service to get the energy usage data for a user for the last X days
    // Created after  the need of url calling from insight service to usage service*/

    public UsageDto getXDaysUsageForUser(Long userId, int days) {
        log.info("Getting usage for userId {} for last {} days", userId, days);
        final List<DeviceDto> devicesDto = deviceClient.getAllDeviceForUser(userId);

        if (devicesDto == null || devicesDto.isEmpty()) {
            log.info("No devices found for userId {}", userId);
            return UsageDto.builder()
                    .userId(userId)
                    .device(List.of())
                    .build();
        }

        final List<Device> devices = devicesDto.stream()
                .map(dto -> Device.builder()
                        .id(dto.id())
                        .name(dto.name())
                        .type(dto.type())
                        .location(dto.location())
                        .userId(dto.userId())
                        .build())
                .toList();

        List<String> deviceIdString = devices.stream()
                .map(Device::getId)
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .toList();

        if (deviceIdString.isEmpty()) {
            log.warn("All devices for userId {} had null IDs", userId);
            return UsageDto.builder()
                    .userId(userId)
                    .device(devicesDto)
                    .build();
        }

        final Instant now = Instant.now();
        final Instant start = now.minusSeconds((long) days * 24 * 3600);

        Map<Long, Double> aggregatedMap = fetchAggregatedEnergyMap(userId, start, now, deviceIdString);
        if (aggregatedMap == null) {
            return UsageDto.builder()
                    .userId(userId)
                    .device(List.of())
                    .build();
        }

        for (Device device : devices) {
            if (device == null || device.getId() == null) continue;
            device.setEnergyConsumed(aggregatedMap.getOrDefault(device.getId(), 0.0));
        }

        log.info("Aggregated energy consumed for userId {}: {}", userId, aggregatedMap);

        final List<DeviceDto> resultDevices = devices.stream()
                .map(device -> DeviceDto.builder()
                        .id(device.getId())
                        .name(device.getName())
                        .type(device.getType())
                        .location(device.getLocation())
                        .userId(device.getUserId())
                        .energyConsumed(device.getEnergyConsumed())
                        .build())
                .toList();

        return UsageDto.builder()
                .userId(userId)
                .device(resultDevices)
                .build();
    }

    private Map<Long, Double> fetchAggregatedEnergyMap(
            Long userId, Instant start, Instant now, List<String> deviceIdString) {

        final String deviceFilter = deviceIdString.stream()
                .map(idStr -> String.format("r[\"%s\"] == \"%s\"", TAG_DEVICE_ID, idStr))
                .collect(Collectors.joining(" or "));

        final String fluxQuery = String.format("""
                        from(bucket: "%s")
                          |> range(start: time(v: "%s"), stop: time(v: "%s"))
                          |> filter(fn: (r) => r["_measurement"] == "%s")
                          |> filter(fn: (r) => r["_field"] == "%s")
                          |> filter(fn: (r) => %s)
                          |> group(columns: ["%s"])
                          |> sum(column: "_value")
                        """,
                influxBucket, start, now, MEASUREMENT_NAME, FIELD_ENERGY_CONSUMED, deviceFilter, TAG_DEVICE_ID);

        final Map<Long, Double> aggregatedMap = new HashMap<>();

        try {
            QueryApi queryApi = influxDBClient.getQueryApi();
            List<FluxTable> tables = queryApi.query(fluxQuery, influxOrg);

            for (FluxTable table : tables) {
                for (FluxRecord fluxRecord : table.getRecords()) {
                    accumulateRecordEnergy(fluxRecord, aggregatedMap);
                }
            }
            return aggregatedMap;
        } catch (Exception e) {
            log.error("Failed to query InfluxDB for userId {}: {}", userId, e.getMessage());
            return Collections.emptyMap();
        }
    }

    private void accumulateRecordEnergy(FluxRecord fluxRecord, Map<Long, Double> aggregatedMap) {
        Object deviceIdObj = fluxRecord.getValueByKey(TAG_DEVICE_ID);
        if (deviceIdObj == null) return;

        String deviceIdStr = deviceIdObj.toString();
        double energyConsumed = fluxRecord.getValueByKey("_value") instanceof Number number
                ? number.doubleValue()
                : 0.0;

        try {
            Long deviceId = Long.valueOf(deviceIdStr);
            aggregatedMap.put(deviceId, aggregatedMap.getOrDefault(deviceId, 0.0) + energyConsumed);
        } catch (NumberFormatException nfe) {
            log.warn("Failed to parse deviceId from flux record: {}", deviceIdStr);
        }
    }
}