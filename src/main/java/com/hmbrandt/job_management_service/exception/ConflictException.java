package com.hmbrandt.job_management_service.exception;

/** El recurso no está en un estado que permita la operación (409). */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
