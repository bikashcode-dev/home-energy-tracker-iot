package com.homeenergy.usage_service.client;

import com.homeenergy.usage_service.dto.DeviceDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

@Component
public class DeviceClient {

    private final RestTemplate restTemplate;

    private final String baseUrl;

    public DeviceClient(@Value("${device.service.url}")
                        String baseUrl){
        this.baseUrl = baseUrl;
        this.restTemplate = new RestTemplate();
    }

    public DeviceDto getDeviceById(Long deviceId){
        String url = UriComponentsBuilder
                .fromUriString(baseUrl)
                .path("/{deviceId}")
                .buildAndExpand(deviceId)
                .toUriString();

        ResponseEntity<DeviceDto>  responseEntity =
                restTemplate.getForEntity(url, DeviceDto.class);
        return responseEntity.getBody();
    }
// this method is used to get all devices for a user by calling the device service
    public List<DeviceDto> getAllDeviceForUser(Long userId) {
        String url = UriComponentsBuilder
                .fromUriString(baseUrl)
                .path("/user/{userId}")
                .buildAndExpand(userId)
                .toUriString();

       ResponseEntity<DeviceDto[]> response =
               restTemplate.getForEntity(url, DeviceDto[].class);
       DeviceDto[] devices = response.getBody();
       return devices == null ? List.of() : List.of(devices);
    }
}
