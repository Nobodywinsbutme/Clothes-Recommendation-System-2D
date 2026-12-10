package com.group10.fashion.common.error;

import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.web.servlet.error.DefaultErrorAttributes;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.WebRequest;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

// body of boot's /error page, used when something fails outside a controller (e.g. in a filter).
// same shape as ApiError so the frontend reads every error the same way
@Component
public class ApiErrorAttributes extends DefaultErrorAttributes {

    @Override
    public Map<String, Object> getErrorAttributes(WebRequest request, ErrorAttributeOptions options) {
        // defaults() leaves out exception, trace and the raw message, so nothing internal leaks
        Map<String, Object> base = super.getErrorAttributes(request, ErrorAttributeOptions.defaults());
        int status = base.get("status") instanceof Integer s ? s : 500;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        body.put("error", base.get("error"));
        body.put("message", ErrorMessages.forStatus(status));
        body.put("path", base.get("path"));
        body.put("timestamp", Instant.now());
        return body;
    }
}
