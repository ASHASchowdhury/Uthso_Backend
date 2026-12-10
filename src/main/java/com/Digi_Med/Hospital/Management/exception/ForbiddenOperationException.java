package com.Digi_Med.Hospital.Management.exception;

import org.springframework.http.HttpStatus;

/** 403 decided by data, not by role (e.g. only the board chair may record an outcome). */
public class ForbiddenOperationException extends ApiException {
    public ForbiddenOperationException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
