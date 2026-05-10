package com.recruiter.portal.service;

public class CheckoutNotAvailableException extends RuntimeException {
    public CheckoutNotAvailableException(String message) {
        super(message);
    }
}
