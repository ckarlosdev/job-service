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
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** Avisa por WhatsApp y por email cuando se publica un día del schedule. */
@Component
public class SchedulePublishedNotifier {
    private static final Logger log = LoggerFactory.getLogger(SchedulePublishedNotifier.class);

    // "Monday, January 4, 2027"
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US);

    private static final String SCHEDULE_URL = "https://ckarlosdev.github.io/schedule/";

    // BOM que agrega el Bloc de notas, leído como ISO_8859_1
    private static final String UTF8_BOM = "\u00EF\u00BB\u00BF";

    // Mismo estilo que el email de change orders
    private static final String EMAIL_HTML = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <style>
                body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; line-height: 1.6; color: #333333; background-color: #f4f6f8; margin: 0; padding: 20px; }
                .container { max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 8px; overflow: hidden; border: 1px solid #e1e4e8; }
                .header { background-color: #1e293b; color: #ffffff; padding: 24px; }
                .header h2 { margin: 0; font-size: 20px; font-weight: 600; }
                .content { padding: 24px; }
                .footer { background-color: #f8fafc; padding: 16px 24px; font-size: 12px; color: #94a3b8; text-align: center; border-top: 1px solid #edf2f7; }
              </style>
            </head>
            <body>
              <div class="container">
                <div class="header"><h2>Schedule Published</h2></div>
                <div class="content">
                  <p style="margin-top: 0;">%1$s</p>
                  <p style="margin-bottom: 0;">You can view the information at the following link:<br><a href="%2$s">%2$s</a></p>
                </div>
                <div class="footer">HMBrandt System • Automated Notification</div>
              </div>
            </body>
            </html>
            """;

    private final NotificationClient notificationClient;
    private final Path whatsAppRecipientsFile;
    private final Path emailRecipientsFile;
    private final String templateName;

    public SchedulePublishedNotifier(
            NotificationClient notificationClient,
            @Value("${services.notification.whatsapp.recipients-file}") String whatsAppRecipientsFile,
            @Value("${services.notification.whatsapp.schedule-template}") String templateName,
            @Value("${services.notification.email.schedule-recipients-file}") String emailRecipientsFile) {
        this.notificationClient = notificationClient;
        this.whatsAppRecipientsFile = Path.of(whatsAppRecipientsFile);
        this.emailRecipientsFile = Path.of(emailRecipientsFile);
        this.templateName = templateName;
    }

    // Después del commit: no se avisa de un día que no llegó a guardarse
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDayPublished(DayPublishedEvent event) {
        // Canales independientes: si uno falla o no tiene destinatarios, el otro se envía igual
        String date = event.date().format(DATE_FORMAT);
        String message = "The schedule for " + date + " has been published.";
        sendWhatsApp(date, message);
        sendEmail(date, message);
    }

    private void sendWhatsApp(String date, String message) {
        // "+1 (414) 555-0100" se envía como 14145550100
        String to = readRecipients(whatsAppRecipientsFile, number -> number.replaceAll("[^0-9]", ""));
        if (to.isEmpty()) {
            log.warn("Schedule for {} published without WhatsApp notification: no recipients in {}",
                    date, whatsAppRecipientsFile);
            return;
        }

        // Sin plantilla configurada se envía texto libre. Con plantilla, el enlace va en el texto aprobado en Meta.
        notificationClient.sendWhatsAppNotification(StringUtils.hasText(templateName)
                ? NotificationWhatsAppRequest.template(to, templateName, List.of(date))
                : NotificationWhatsAppRequest.text(to,
                        message + "\n\nYou can view the information at the following link:\n" + SCHEDULE_URL));
    }

    private void sendEmail(String date, String message) {
        String to = readRecipients(emailRecipientsFile, email -> email.contains("@") ? email.trim() : "");
        if (to.isEmpty()) {
            log.warn("Schedule for {} published without email notification: no recipients in {}",
                    date, emailRecipientsFile);
            return;
        }

        notificationClient.sendEmailNotification(to, "Schedule Published - " + date, EMAIL_HTML.formatted(message, SCHEDULE_URL));
    }

    /**
     * Se lee en cada envío, así los cambios en el archivo aplican sin reiniciar. Un destinatario por línea (o
     * separados por coma); lo que sigue a # es comentario.
     *
     * @param normalize limpia cada destinatario; vacío = se descarta
     */
    private static String readRecipients(Path file, UnaryOperator<String> normalize) {
        if (!Files.exists(file)) {
            return "";
        }
        try {
            // ISO_8859_1 acepta cualquier byte: un comentario con acentos en ANSI no impide leer el resto
            return Files.readAllLines(file, StandardCharsets.ISO_8859_1).stream()
                    .map(line -> line.startsWith(UTF8_BOM) ? line.substring(UTF8_BOM.length()) : line)
                    .map(line -> line.split("#", 2)[0])
                    .flatMap(line -> Arrays.stream(line.split(",")))
                    .map(normalize)
                    .filter(recipient -> !recipient.isEmpty())
                    .distinct()
                    .collect(Collectors.joining(","));
        } catch (IOException e) {
            log.error("Error reading the recipients file {}: {}", file, e.getMessage());
            return "";
        }
    }
}
