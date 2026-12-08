package com.hmbrandt.job_management_service.report.core;

import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.GlobalExceptionHandler;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Errores de los endpoints de reportes, siempre en JSON con el formato del proyecto
 * ({@code {timestamp, message, status}}). Limitado al paquete {@code report}: no altera las respuestas
 * del resto de la API. Las excepciones que no maneja aquí (p. ej. {@code ValidationException} → 400)
 * siguen en {@link GlobalExceptionHandler}.
 */
@RestControllerAdvice(basePackages = "com.hmbrandt.job_management_service.report")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ReportExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ReportExceptionHandler.class);

    @ExceptionHandler({ResourceNotFoundException.class, EntityNotFoundException.class})
    public ResponseEntity<Map<String, Object>> handleNotFound(RuntimeException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex) {
        return error(HttpStatus.FORBIDDEN, "You are not allowed to access this report.");
    }

    /** ID no numérico en la ruta (p. ej. {@code /change-orders/abc/pdf}) → 400 con el formato de validación. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return GlobalExceptionHandler.validationErrorResponse("Validation failed",
                List.of(new FieldErrorDetail(ex.getName(), "Invalid value")));
    }

    /** El detalle técnico solo va al log; el cliente recibe un mensaje genérico. */
    @ExceptionHandler(ReportGenerationException.class)
    public ResponseEntity<Map<String, Object>> handleGenerationError(ReportGenerationException ex) {
        log.error("Report generation failed: {}", ex.getMessage(), ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "The report could not be generated.");
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now());
        body.put("message", message);
        body.put("status", status.value());
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
