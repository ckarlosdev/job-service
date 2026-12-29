package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.client.NotificationClient;
import com.hmbrandt.job_management_service.dto.notification.NotificationWhatsAppRequest;
import com.hmbrandt.job_management_service.dto.schedule.DayPublishedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Avisa por WhatsApp cuando se publica un día del schedule. */
@Component
public class SchedulePublishedNotifier {
    private static final Logger log = LoggerFactory.getLogger(SchedulePublishedNotifier.class);

    // "Monday, January 4, 2027"
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US);

    private final NotificationClient notificationClient;
    private final Path recipientsFile;
    private final String templateName;

    public SchedulePublishedNotifier(
            NotificationClient notificationClient,
            @Value("${services.notification.whatsapp.recipients-file}") String recipientsFile,
            @Value("${services.notification.whatsapp.schedule-template}") String templateName) {
        this.notificationClient = notificationClient;
        this.recipientsFile = Path.of(recipientsFile);
        this.templateName = templateName;
    }

    // Después del commit: no se avisa de un día que no llegó a guardarse
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDayPublished(DayPublishedEvent event) {
        String to = readRecipients();
        if (to.isEmpty()) {
            log.warn("Schedule {} published without WhatsApp notification: no recipients in {}",
                    event.date(), recipientsFile);
            return;
        }

        String date = event.date().format(DATE_FORMAT);
        // Sin plantilla configurada se envía texto libre
        notificationClient.sendWhatsAppNotification(StringUtils.hasText(templateName)
                ? NotificationWhatsAppRequest.template(to, templateName, List.of(date))
                : NotificationWhatsAppRequest.text(to, "The schedule for " + date + " has been published."));
    }

    /**
     * Se lee en cada envío, así los cambios en el archivo aplican sin reiniciar. Un número por línea (o
     * separados por coma); lo que sigue a # es comentario. "+1 (414) 555-0100" se envía como 14145550100.
     */
    private String readRecipients() {
        if (!Files.exists(recipientsFile)) {
            return "";
        }
        try {
            // ISO_8859_1 acepta cualquier byte: un comentario con acentos en ANSI no impide leer los números
            return Files.readAllLines(recipientsFile, StandardCharsets.ISO_8859_1).stream()
                    .map(line -> line.split("#", 2)[0])
                    .flatMap(line -> Arrays.stream(line.split(",")))
                    .map(number -> number.replaceAll("[^0-9]", ""))
                    .filter(number -> !number.isEmpty())
                    .distinct()
                    .collect(Collectors.joining(","));
        } catch (IOException e) {
            log.error("Error reading the WhatsApp recipients file {}: {}", recipientsFile, e.getMessage());
            return "";
        }
    }
}
