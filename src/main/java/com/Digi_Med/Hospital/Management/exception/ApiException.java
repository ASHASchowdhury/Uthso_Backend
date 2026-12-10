package com.Digi_Med.Hospital.Management.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Base for errors returned to the client as {code, message, field?}. */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String field;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, String field) {
        super(message);
        this.status = status;
        this.code = code;
        this.field = field;
    }
}
