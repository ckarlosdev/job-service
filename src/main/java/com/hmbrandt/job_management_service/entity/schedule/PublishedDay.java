package com.hmbrandt.job_management_service.entity.schedule;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Fila de {@code published_days}: un día del schedule publicado.
 * No es una entidad JPA: la tabla se lee con JDBC para obtener published_at como instante UTC exacto
 * (ver {@link com.hmbrandt.job_management_service.repository.schedule.PublishedDayRepository}).
 */
public record PublishedDay(LocalDate date, Instant publishedAt, String publishedBy) {
}
