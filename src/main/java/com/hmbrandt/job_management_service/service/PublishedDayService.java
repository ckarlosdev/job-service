package com.hmbrandt.job_management_service.service;

import com.hmbrandt.job_management_service.dto.schedule.DayPublishedEvent;
import com.hmbrandt.job_management_service.dto.schedule.PublishedDayResponse;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.repository.schedule.PublishedDayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PublishedDayService {
    static final String FALLBACK_USER = "SYSTEM_FALLBACK";

    private final PublishedDayRepository repository;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public List<PublishedDayResponse> getPublishedDays(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new UnprocessableEntityException("La fecha 'from' no puede ser posterior a 'to'.");
        }
        return repository.findBetween(from, to)
                .stream()
                .map(PublishedDayResponse::from)
                .toList();
    }

    /**
     * Idempotente: si el día ya estaba publicado se devuelve tal cual (mismo publishedAt y publishedBy).
     * Va en una transacción: con un duplicado, el INSERT IGNORE deja un bloqueo compartido sobre la fila
     * existente hasta el commit, así un DELETE concurrente no puede borrarla antes del SELECT.
     * Solo una publicación nueva genera el aviso ({@link SchedulePublishedNotifier}); repetir el PUT no lo reenvía.
     */
    @Transactional
    public PublishedDayResponse publishDay(LocalDate date) {
        if (repository.insertIgnore(date, currentUser()) == 1) {
            events.publishEvent(new DayPublishedEvent(date));
        }
        return repository.findByDate(date)
                .map(PublishedDayResponse::from)
                .orElseThrow(() -> new IllegalStateException("Published day not found after insert: " + date));
    }

    /** Idempotente: despublicar un día que no está publicado no es un error. */
    @Transactional
    public void unpublishDay(LocalDate date) {
        repository.deleteByDate(date);
    }

    // publishedBy sale siempre del usuario de la sesión (el token), nunca del cuerpo del request.
    // Nunca devuelve null ni vacío: el INSERT IGNORE convertiría un NULL en '' en vez de fallar.
    private String currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && StringUtils.hasText(authentication.getName())) {
            return authentication.getName();
        }
        return FALLBACK_USER;
    }
}
