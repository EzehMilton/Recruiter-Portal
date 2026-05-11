package com.recruiter.portal.service;

import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;

public interface StripeSessionClient {
    Session create(SessionCreateParams params, String idempotencyKey) throws StripeException;

    Session retrieve(String sessionId) throws StripeException;
}
