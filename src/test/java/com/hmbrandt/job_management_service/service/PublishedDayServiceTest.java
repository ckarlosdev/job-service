package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.schedule.DayPublishedEvent;
import com.hmbrandt.job_management_service.entity.schedule.PublishedDay;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.repository.schedule.PublishedDayRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublishedDayServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 2);

    @Mock
    private PublishedDayRepository repository;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private PublishedDayService service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void publishDay_usesTokenUserAndReturnsStoredRow() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("Demo User", null, AuthorityUtils.NO_AUTHORITIES));
        PublishedDay stored = new PublishedDay(DATE, Instant.parse("2026-11-02T16:05:00Z"), "Demo User");
        when(repository.insertIgnore(DATE, "Demo User")).thenReturn(1);
        when(repository.findByDate(DATE)).thenReturn(Optional.of(stored));

        var result = service.publishDay(DATE);

        verify(events).publishEvent(new DayPublishedEvent(DATE));
        assertThat(result.date()).isEqualTo(DATE);
        assertThat(result.publishedAt()).isEqualTo(Instant.parse("2026-11-02T16:05:00Z"));
        assertThat(result.publishedBy()).isEqualTo("Demo User");
    }

    @Test
    void publishDay_alreadyPublished_returnsOriginalPublisher() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("Other User", null, AuthorityUtils.NO_AUTHORITIES));
        PublishedDay original = new PublishedDay(DATE, Instant.parse("2026-11-02T16:05:00Z"), "Demo User");
        when(repository.findByDate(DATE)).thenReturn(Optional.of(original));

        var result = service.publishDay(DATE);

        verify(repository).insertIgnore(DATE, "Other User");
        verifyNoInteractions(events);
        assertThat(result.publishedBy()).isEqualTo("Demo User");
    }

    @Test
    void publishDay_withoutRealUser_usesFallback() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        when(repository.findByDate(DATE)).thenReturn(Optional.of(
                new PublishedDay(DATE, Instant.now(), PublishedDayService.FALLBACK_USER)));

        service.publishDay(DATE);

        verify(repository).insertIgnore(DATE, PublishedDayService.FALLBACK_USER);
    }

    @Test
    void getPublishedDays_withFromAfterTo_throws422() {
        assertThatThrownBy(() -> service.getPublishedDays(DATE, DATE.minusDays(1)))
                .isInstanceOf(UnprocessableEntityException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void getPublishedDays_mapsRows() {
        when(repository.findBetween(DATE, DATE)).thenReturn(List.of(
                new PublishedDay(DATE, Instant.parse("2026-11-02T16:05:00Z"), "Demo User")));

        assertThat(service.getPublishedDays(DATE, DATE))
                .singleElement()
                .satisfies(day -> assertThat(day.publishedBy()).isEqualTo("Demo User"));
    }

    @Test
    void unpublishDay_deletesByDate() {
        service.unpublishDay(DATE);
        verify(repository).deleteByDate(DATE);
    }
}
