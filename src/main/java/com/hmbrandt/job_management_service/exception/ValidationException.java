package com.hmbrandt.job_management_service.exception;

import java.util.List;

/** Errores de validación del request (400) con la lista completa de campos inválidos. */
public class ValidationException extends RuntimeException {
    private final List<FieldErrorDetail> errors;

    public ValidationException(List<FieldErrorDetail> errors) {
        this("Validation failed", errors);
    }

    public ValidationException(String message, List<FieldErrorDetail> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public List<FieldErrorDetail> getErrors() {
        return errors;
    }
}
