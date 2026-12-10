package com.Digi_Med.Hospital.Management.exception;

import org.springframework.http.HttpStatus;

/** The CUP inference service failed or timed out. The doctor's checked inputs are kept. */
public class InferenceUnavailableException extends ApiException {
    public InferenceUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "AI is unavailable, try again");
        initCause(cause);
    }
}
