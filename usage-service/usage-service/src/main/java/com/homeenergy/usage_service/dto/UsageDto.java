package com.homeenergy.usage_service.dto;
// This is a DTO class for Usage data transfer object
// This record is use for helping  usage service to transfer data to insight service
// Note )= this record is implemented after need of url colling

import lombok.Builder;

import java.util.List;

@Builder
public record UsageDto (
    Long userId,
    List<DeviceDto> device
){
}
