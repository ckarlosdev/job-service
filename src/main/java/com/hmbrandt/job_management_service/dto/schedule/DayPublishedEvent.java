package com.hmbrandt.job_management_service.dto.schedule;

import java.time.LocalDate;

/** Un día del schedule pasó de no publicado a publicado. */
public record DayPublishedEvent(LocalDate date) {
}
