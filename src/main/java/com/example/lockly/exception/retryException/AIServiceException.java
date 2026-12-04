package com.example.lockly.exception.retryException;

import org.springframework.http.HttpStatus;

public class AIServiceException extends RetryableAppException {

    public AIServiceException(String message, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, message, cause);
    }
}
