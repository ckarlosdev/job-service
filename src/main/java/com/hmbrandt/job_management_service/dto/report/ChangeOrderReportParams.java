package com.hmbrandt.job_management_service.dto.report;

import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ValidationException;

import java.util.ArrayList;
import java.util.List;

/**
 * Datos de presentación que este microservicio no almacena (el Job y el empleado viven en otros servicios)
 * y que el frontend envía como query params opcionales. Solo se muestran en el documento: no se usan para
 * buscar ni autorizar, y la plantilla los escapa.
 */
public record ChangeOrderReportParams(String jobNumber, String jobName, String employeeName) {

    static final int MAX_JOB_NUMBER_LENGTH = 50;
    static final int MAX_NAME_LENGTH = 150;

    public static final ChangeOrderReportParams EMPTY = new ChangeOrderReportParams(null, null, null);

    /** Normaliza (trim, vacío → null) y valida; acumula todos los errores en una {@link ValidationException}. */
    public static ChangeOrderReportParams of(String jobNumber, String jobName, String employeeName) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        ChangeOrderReportParams params = of("", jobNumber, jobName, employeeName, errors);
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return params;
    }

    /**
     * Igual que {@link #of(String, String, String)} pero sin lanzar: agrega los errores a {@code errors}, con la
     * ruta {@code pathPrefix + campo} (p. ej. {@code [2].jobName} en el body de una lista).
     */
    public static ChangeOrderReportParams of(String pathPrefix, String jobNumber, String jobName, String employeeName,
                                             List<FieldErrorDetail> errors) {
        return new ChangeOrderReportParams(
                normalize(pathPrefix, "jobNumber", jobNumber, MAX_JOB_NUMBER_LENGTH, errors),
                normalize(pathPrefix, "jobName", jobName, MAX_NAME_LENGTH, errors),
                normalize(pathPrefix, "employeeName", employeeName, MAX_NAME_LENGTH, errors)
        );
    }

    private static String normalize(String pathPrefix, String field, String value, int maxLength,
                                    List<FieldErrorDetail> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            errors.add(new FieldErrorDetail(pathPrefix + field,
                    field + " must be at most " + maxLength + " characters."));
        } else if (trimmed.chars().anyMatch(Character::isISOControl)) {
            errors.add(new FieldErrorDetail(pathPrefix + field, field + " must not contain control characters."));
        }
        return trimmed;
    }
}
