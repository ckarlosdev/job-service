package com.hmbrandt.job_management_service.exception;

/** Error de validación de un campo. {@code path} usa el formato tasks[0].lines[1].quantity. */
public record FieldErrorDetail(String path, String message) {}
