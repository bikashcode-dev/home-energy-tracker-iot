package com.homeenergy.alert_service.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity

@Table(name = "alert")
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)


    @Column(name = "id")
    private Long id;
    @Column(name = "user_id")
    private Long userID;
    @Column(name = "send")
    private boolean send;
    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
