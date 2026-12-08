package com.group10.fashion.common.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;

// the base class already maps the standard spring mvc exceptions (bad json, unknown path,
// wrong method, ...) to a status; we only replace the body with ApiError
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ApiError.FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
            .map(f -> new ApiError.FieldError(f.getField(), f.getDefaultMessage()))
            .toList();
        ApiError body = ApiError.withFieldErrors(400, ErrorMessages.BAD_REQUEST, path(request), fields);
        return ResponseEntity.status(400).headers(headers).body(body);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object ignoredBody, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // only reasons our own code sets are safe to show; library messages may leak internals
        String message = ex instanceof ResponseStatusException rse && rse.getReason() != null
            ? rse.getReason()
            : ErrorMessages.forStatus(status.value());
        if (status.is5xxServerError()) {
            log.error("request failed: {}", path(request), ex);
        }
        return ResponseEntity.status(status).headers(headers).body(ApiError.of(status.value(), message, path(request)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("unexpected error on {}", request.getRequestURI(), ex);
        return ResponseEntity.status(500).body(ApiError.of(500, ErrorMessages.SERVER_ERROR, request.getRequestURI()));
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest swr ? swr.getRequest().getRequestURI() : null;
    }
}
