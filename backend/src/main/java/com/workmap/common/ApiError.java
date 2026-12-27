package com.workmap.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Object details, String timestamp) {

    public static ApiError of(String code, String message, Object details) {
        return new ApiError(code, message, details, Instant.now().toString());
    }
}