package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.schedule.PublishedDayResponse;
import com.hmbrandt.job_management_service.service.PublishedDayService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v2/job-management/published-days")
@RequiredArgsConstructor
public class PublishedDayController {
    private final PublishedDayService publishedDayService;

    // Días publicados entre from y to (ambos incluidos), ordenados por fecha
    @GetMapping
    public ResponseEntity<List<PublishedDayResponse>> getPublishedDays(
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(publishedDayService.getPublishedDays(from, to));
    }

    // Publicar un día (idempotente, sin body: publishedBy sale del token)
    @PutMapping("/{date}")
    public ResponseEntity<PublishedDayResponse> publishDay(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(publishedDayService.publishDay(date));
    }

    // Despublicar un día (idempotente)
    @DeleteMapping("/{date}")
    public ResponseEntity<Void> unpublishDay(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        publishedDayService.unpublishDay(date);
        return ResponseEntity.noContent().build();
    }
}
