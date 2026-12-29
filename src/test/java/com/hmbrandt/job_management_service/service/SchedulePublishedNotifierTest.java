package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.client.NotificationClient;
import com.hmbrandt.job_management_service.dto.schedule.DayPublishedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Lectura del archivo de números y request HTTP que recibe el notification-service. */
class SchedulePublishedNotifierTest {

    private static final DayPublishedEvent EVENT = new DayPublishedEvent(LocalDate.of(2027, 1, 4));

    @TempDir
    private Path dir;

    private Path recipients;
    private Path emails;
    private MockRestServiceServer server;
    private NotificationClient client;

    @BeforeEach
    void setUp() {
        recipients = dir.resolve("whatsapp-recipients.txt");
        emails = dir.resolve("schedule-email-recipients.txt");
        RestClient.Builder builder = RestClient.builder().baseUrl("http://notifications");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new NotificationClient(builder.build(), "test-key");
    }

    private void publish(String templateName) {
        new SchedulePublishedNotifier(client, recipients.toString(), templateName, emails.toString())
                .onDayPublished(EVENT);
    }

    @Test
    void withoutTemplate_sendsTextMessage() throws IOException {
        Files.writeString(recipients, "15551234567");
        server.expect(requestTo("http://notifications/api/v2/notifications/whatsapp"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"to": "15551234567",
                         "message": "The schedule for Monday, January 4, 2027 has been published.\\n\\nYou can view the information at the following link:\\nhttps://ckarlosdev.github.io/schedule/"}
                        """, true))
                .andRespond(withSuccess());

        publish("");

        server.verify();
    }

    @Test
    void withTemplate_sendsTemplateToAllNumbers() throws IOException {
        // BOM inicial como el que agrega el Bloc de notas
        Files.writeString(recipients, "\uFEFF# equipo\n+1 (555) 123-4567  # Demo 1\n\n15557654321, 15551234567\n");
        server.expect(requestTo("http://notifications/api/v2/notifications/whatsapp"))
                .andExpect(content().json("""
                        {"to": "15551234567,15557654321",
                         "templateName": "schedule_published",
                         "templateParams": ["Monday, January 4, 2027"]}
                        """, true))
                .andRespond(withSuccess());

        publish("schedule_published");

        server.verify();
    }

    @Test
    void withoutRecipientsFiles_sendsNothing() {
        // Sin expectativas: cualquier request haría fallar verify()
        publish("");

        server.verify();
    }

    @Test
    void withOnlyEmailRecipients_sendsOnlyEmail() throws IOException {
        Files.writeString(emails,
                "\uFEFFdemo1@example.com  # Demo 1\n# equipo\n\nnot-an-email\n demo2@example.com, demo1@example.com\n");
        server.expect(requestTo("http://notifications/api/v2/notifications/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(jsonPath("$.to").value("demo1@example.com,demo2@example.com"))
                .andExpect(jsonPath("$.subject").value("Schedule Published - Monday, January 4, 2027"))
                .andExpect(jsonPath("$.htmlContent").value(
                        containsString("The schedule for Monday, January 4, 2027 has been published.")))
                .andExpect(jsonPath("$.htmlContent").value(
                        containsString("<a href=\"https://ckarlosdev.github.io/schedule/\">")))
                .andRespond(withSuccess());

        publish("");

        server.verify();
    }

    @Test
    void whenWhatsAppFails_stillSendsEmail() throws IOException {
        Files.writeString(recipients, "15551234567");
        Files.writeString(emails, "demo@example.com");
        server.expect(requestTo("http://notifications/api/v2/notifications/whatsapp"))
                .andRespond(withServerError());
        server.expect(requestTo("http://notifications/api/v2/notifications/email"))
                .andRespond(withSuccess());

        publish("");

        server.verify();
    }

    @Test
    void whenNotificationServiceFails_doesNotThrow() throws IOException {
        Files.writeString(recipients, "15551234567");
        server.expect(requestTo("http://notifications/api/v2/notifications/whatsapp"))
                .andRespond(withServerError());

        assertThatCode(() -> publish("")).doesNotThrowAnyException();

        server.verify();
    }
}
