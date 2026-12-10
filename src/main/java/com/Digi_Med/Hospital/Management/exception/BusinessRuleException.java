package com.Digi_Med.Hospital.Management.exception;

import org.springframework.http.HttpStatus;

/** 422: the request is well formed but breaks a clinical or workflow rule. */
public class BusinessRuleException extends ApiException {
    public BusinessRuleException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    public BusinessRuleException(String code, String message, String field) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message, field);
    }
}
