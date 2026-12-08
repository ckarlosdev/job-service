package com.hmbrandt.job_management_service.report.core;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Construye las respuestas HTTP de los reportes con headers consistentes para todos los endpoints. */
public final class ReportResponses {

    private ReportResponses() {
    }

    /**
     * 200 con el PDF como adjunto: {@code Content-Type: application/pdf},
     * {@code Content-Disposition: attachment; filename="..."} y {@code Cache-Control: no-store}
     * (el documento contiene datos de negocio y no debe quedar en cachés intermedias).
     */
    public static ResponseEntity<byte[]> pdfAttachment(GeneratedReport report) {
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(report.fileName())
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(report.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(report.content());
    }
}
