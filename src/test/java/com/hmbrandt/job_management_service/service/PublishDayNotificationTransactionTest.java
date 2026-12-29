package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.client.NotificationClient;
import com.hmbrandt.job_management_service.dto.notification.NotificationWhatsAppRequest;
import com.hmbrandt.job_management_service.entity.schedule.PublishedDay;
import com.hmbrandt.job_management_service.repository.schedule.PublishedDayRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Transacciones y eventos reales de Spring (sin BD): el aviso sale tras el commit y nunca tras un rollback. */
@SpringJUnitConfig(PublishDayNotificationTransactionTest.Config.class)
class PublishDayNotificationTransactionTest {

    private static final LocalDate DATE = LocalDate.of(2027, 1, 4);

    @TempDir
    static Path dir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        Path recipients = Files.writeString(dir.resolve("recipients.txt"), "15551234567");
        registry.add("services.notification.whatsapp.recipients-file", recipients::toString);
        registry.add("services.notification.whatsapp.schedule-template", () -> "");
        Path emails = Files.writeString(dir.resolve("emails.txt"), "demo@example.com");
        registry.add("services.notification.email.schedule-recipients-file", emails::toString);
    }

    @Autowired
    private PublishedDayService service;

    @MockBean
    private PublishedDayRepository repository;

    @MockBean
    private NotificationClient notificationClient;

    @Test
    void newlyPublishedDay_notifiesAfterCommit() {
        when(repository.insertIgnore(eq(DATE), any())).thenReturn(1);
        when(repository.findByDate(DATE)).thenReturn(Optional.of(new PublishedDay(DATE, Instant.now(), "Demo User")));

        service.publishDay(DATE);

        verify(notificationClient).sendWhatsAppNotification(NotificationWhatsAppRequest.text(
                "15551234567", "The schedule for Monday, January 4, 2027 has been published."
                        + "\n\nYou can view the information at the following link:\nhttps://ckarlosdev.github.io/schedule/"));
        verify(notificationClient).sendEmailNotification(
                eq("demo@example.com"), eq("Schedule Published - Monday, January 4, 2027"), any());
    }

    @Test
    void rolledBackPublish_doesNotNotify() {
        when(repository.insertIgnore(eq(DATE), any())).thenReturn(1);
        when(repository.findByDate(DATE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publishDay(DATE)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(notificationClient);
    }

    @Configuration
    @EnableTransactionManagement
    @Import({PublishedDayService.class, SchedulePublishedNotifier.class})
    static class Config {
        @Bean
        PlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(Object transaction, TransactionDefinition definition) {
                }

                @Override
                protected void doCommit(DefaultTransactionStatus status) {
                }

                @Override
                protected void doRollback(DefaultTransactionStatus status) {
                }
            };
        }
    }
}
