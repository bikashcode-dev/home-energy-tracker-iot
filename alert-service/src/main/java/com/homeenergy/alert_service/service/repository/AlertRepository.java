package com.homeenergy.alert_service.service.repository;

import com.homeenergy.alert_service.service.entity.Alert;
import org.springframework.data.jpa.repository.JpaRepository;


public interface AlertRepository extends JpaRepository<Alert,Long> {
}
