package com.group10.fashion.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        int status,
        String error,
        String message,
        String path,
        Instant timestamp,
        List<FieldError> fieldErrors) {

    public record FieldError(String field, String message) {}

    public static ApiError of(int status, String message, String path) {
        return new ApiError(status, reasonPhrase(status), message, path, Instant.now(), null);
    }

    public static ApiError withFieldErrors(int status, String message, String path, List<FieldError> fieldErrors) {
        return new ApiError(status, reasonPhrase(status), message, path, Instant.now(), fieldErrors);
    }

    private static String reasonPhrase(int status) {
        HttpStatus known = HttpStatus.resolve(status);
        return known != null ? known.getReasonPhrase() : "Error";
    }
}
