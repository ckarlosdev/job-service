package com.hmbrandt.job_management_service.dto.schedule;

import com.hmbrandt.job_management_service.entity.schedule.PublishedDay;

import java.time.Instant;
import java.time.LocalDate;

/** { "date": "2026-11-02", "publishedAt": "2026-11-02T16:05:00Z", "publishedBy": "Demo User" } */
public record PublishedDayResponse(
        LocalDate date,
        Instant publishedAt,
        String publishedBy
) {
    public static PublishedDayResponse from(PublishedDay day) {
        return new PublishedDayResponse(day.date(), day.publishedAt(), day.publishedBy());
    }
}
