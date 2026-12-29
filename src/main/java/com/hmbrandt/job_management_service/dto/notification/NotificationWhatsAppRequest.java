package com.hmbrandt.job_management_service.dto.notification;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Body de POST /api/v2/notifications/whatsapp: texto libre (message) o plantilla (templateName + templateParams).
 * Los campos null no se envían.
 *
 * @param to números separados por coma, solo dígitos con código de país
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NotificationWhatsAppRequest(
        String to,
        String message,
        String templateName,
        List<String> templateParams
) {
    public static NotificationWhatsAppRequest text(String to, String message) {
        return new NotificationWhatsAppRequest(to, message, null, null);
    }

    public static NotificationWhatsAppRequest template(String to, String templateName, List<String> templateParams) {
        return new NotificationWhatsAppRequest(to, null, templateName, templateParams);
    }
}
