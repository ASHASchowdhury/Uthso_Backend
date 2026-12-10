package com.Digi_Med.Hospital.Management.exception;

import org.springframework.http.HttpStatus;

public class AssistantUnavailableException extends ApiException {
    public AssistantUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "ASSISTANT_UNAVAILABLE", "Ask Utsho is unavailable, try again");
        initCause(cause);
    }
}
