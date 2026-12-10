package com.Digi_Med.Hospital.Management.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, String field, List<FieldProblem> errors,
                       Instant timestamp, String path) {

    public record FieldProblem(String field, String message) { }

    public static ApiError of(String code, String message, String field, String path) {
        return new ApiError(code, message, field, null, Instant.now(), path);
    }
}
