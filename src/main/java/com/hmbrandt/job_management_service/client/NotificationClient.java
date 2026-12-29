package com.hmbrandt.job_management_service.client;

import com.hmbrandt.job_management_service.dto.notification.NotificationEmailRequest;
import com.hmbrandt.job_management_service.dto.notification.NotificationWhatsAppRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class NotificationClient {
    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);
    private final RestClient notificationRestClient;
    private final String apiKey;

    public NotificationClient(
            RestClient notificationRestClient,
            @Value("${services.notification.api-key}") String apiKey) {
        this.notificationRestClient = notificationRestClient;
        this.apiKey = apiKey;
    }

    public void sendEmailNotification(String to, String subject, String htmlContent) {
        try {
            NotificationEmailRequest request = new NotificationEmailRequest(to, subject, htmlContent);

            notificationRestClient.post()
                    .uri("/api/v2/notifications/email")
                    .header("x-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

            log.info("Notification request successfully sent for: {}", to);

        } catch (Exception e) {
            // Se captura la excepción para evitar que un fallo en la notificación rompa la transacción principal
            log.error("Error communicating with the notification-service for {}: {}", to, e.getMessage());
        }
    }

    public void sendWhatsAppNotification(NotificationWhatsAppRequest request) {
        try {
            notificationRestClient.post()
                    .uri("/api/v2/notifications/whatsapp")
                    .header("x-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

            log.info("WhatsApp notification request successfully sent");

        } catch (Exception e) {
            // Igual que el email: un fallo en la notificación no debe romper la operación principal
            log.error("Error sending WhatsApp notification to the notification-service: {}", e.getMessage());
        }
    }
}
