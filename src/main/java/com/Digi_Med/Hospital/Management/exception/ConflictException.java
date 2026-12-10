package com.Digi_Med.Hospital.Management.exception;

import org.springframework.http.HttpStatus;

/** 409: slot taken, stale version, already signed, duplicate. */
public class ConflictException extends ApiException {
    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public static ConflictException stale(String what) {
        return new ConflictException("STALE_VERSION", what + " was changed by someone else. Reload and try again.");
    }
}
