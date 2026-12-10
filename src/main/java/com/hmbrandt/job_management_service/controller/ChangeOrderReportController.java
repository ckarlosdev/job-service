package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportItem;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportRequest;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.GlobalExceptionHandler;
import com.hmbrandt.job_management_service.exception.ValidationException;
import com.hmbrandt.job_management_service.service.report.ChangeOrderReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Endpoints del reporte PDF de change orders: uno solo (GET) o varios unidos en un documento (POST).
 * Sin {@code produces}: así los errores (400/404/500) se responden en JSON aunque el cliente espere un PDF.
 */
@RestController
@RequestMapping("/api/v2/job-management/reports/change-orders")
@RequiredArgsConstructor
@Tag(name = "Reports", description = "PDF reports")
public class ChangeOrderReportController {

    private final ChangeOrderReportService reportService;

    @Operation(summary = "Download change order PDF",
            description = "Generates the change order report (tasks with crew, resources and their costs, and signatures). "
                    + "Job and employee data are not stored in this service: send them as optional query params.")
    @ApiResponse(responseCode = "200", description = "PDF document",
            content = @Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "Invalid parameters")
    @ApiResponse(responseCode = "404", description = "Change order not found")
    @ApiResponse(responseCode = "500", description = "The report could not be generated")
    @GetMapping("/{changeOrderId}/pdf")
    public ResponseEntity<byte[]> downloadPdf(
            @PathVariable Long changeOrderId,
            @Parameter(description = "Job number shown in the document (max 50)")
            @RequestParam(required = false) String jobNumber,
            @Parameter(description = "Job name shown in the document (max 150)")
            @RequestParam(required = false) String jobName,
            @Parameter(description = "Employee name shown in the document (max 150)")
            @RequestParam(required = false) String employeeName
    ) {
        if (changeOrderId <= 0) {
            throw new ValidationException(List.of(
                    new FieldErrorDetail("changeOrderId", "changeOrderId must be greater than 0.")));
        }
        ChangeOrderReportParams params = ChangeOrderReportParams.of(jobNumber, jobName, employeeName);

        return pdfAttachment(reportService.generatePdf(changeOrderId, params));
    }

    @Operation(summary = "Download several change orders as one PDF",
            description = "Generates the report of each change order, in the order received, and merges them into a "
                    + "single PDF (one request, one print dialog). Each report keeps its own header and page numbering. "
                    + "At most " + ChangeOrderReportRequest.MAX_BATCH_SIZE + " change orders per request; "
                    + "if any of them does not exist, nothing is generated (404).")
    @ApiResponse(responseCode = "200", description = "Merged PDF document",
            content = @Content(mediaType = "application/pdf", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "Invalid body")
    @ApiResponse(responseCode = "404", description = "A change order was not found")
    @ApiResponse(responseCode = "500", description = "The report could not be generated")
    @PostMapping(path = "/pdf", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> downloadCombinedPdf(
            @RequestBody(required = false) List<ChangeOrderReportRequest> requests
    ) {
        List<ChangeOrderReportItem> items = ChangeOrderReportRequest.validateAll(requests);

        return pdfAttachment(reportService.generateCombinedPdf(items));
    }

    /** JSON ilegible (p. ej. {@code [{"changeOrderId":"abc"}]}) → 400 con ruta {@code [0].changeOrderId}. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return GlobalExceptionHandler.unreadableBodyResponse(ex);
    }

    /**
     * 200 con el PDF como adjunto. {@code Cache-Control: no-store}: el documento contiene datos de negocio
     * y no debe quedar en cachés intermedias.
     */
    private static ResponseEntity<byte[]> pdfAttachment(GeneratedReport report) {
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
