package com.homeenergy.alert_service.service;
import com.homeenergy.alert_service.service.entity.Alert;
import com.homeenergy.alert_service.service.repository.AlertRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final AlertRepository alertRepository;

    public EmailService(JavaMailSender mailSender, AlertRepository alertRepository) {
        this.mailSender = mailSender;
        this.alertRepository = alertRepository;
    }

    public void sendEmail(String to ,
                          String subject,
                          String body,
                          Long userID ) {
        log.info("Sending email to: {}, subject: {}, body: {}", to, subject, body);

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setFrom("noreply@homeenergy.com");
        message.setSubject(subject);

        try {
            mailSender.send(message);
            final Alert alert = Alert.builder()
                    .send(true)
                    .dateTime(java.time.LocalDateTime.now())
                    .userID(userID)
                    .build();

            // Save the alert to the database

            alertRepository.saveAndFlush(alert);
            log.info("Email sent successfully to userID: {}", userID);
        }
        catch (Exception e) {
            log.error("Failed to send email to userID: {}. Error: {}", userID, e.getMessage());

            final Alert alertSendFailed = Alert.builder()
                    .send(false)
                    .dateTime(java.time.LocalDateTime.now())
                    .userID(userID)
                    .build();
            // Save the failed alert to the database
            alertRepository.saveAndFlush(alertSendFailed);
        }

        log.info("Email sent successfully to userID: {}", userID);

    }
}
