package com.homeenergy.kafka.event;

import lombok.*;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AlertingEvent {

    private Long userId;
    private String message;
    private double threshold;
    private double energyConsumed;
    private String email;

}
