package com.recruiter.portal.service;

import com.recruiter.portal.config.StripeProperties;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.stereotype.Component;

@Component
public class StripeJavaSessionClient implements StripeSessionClient {
    private final StripeProperties stripeProperties;

    public StripeJavaSessionClient(StripeProperties stripeProperties) {
        this.stripeProperties = stripeProperties;
    }

    @Override
    public Session create(SessionCreateParams params, String idempotencyKey) throws StripeException {
        RequestOptions requestOptions = RequestOptions.builder()
                .setApiKey(stripeProperties.getSecretKey())
                .setIdempotencyKey(idempotencyKey)
                .build();
        return Session.create(params, requestOptions);
    }

    @Override
    public Session retrieve(String sessionId) throws StripeException {
        RequestOptions requestOptions = RequestOptions.builder()
                .setApiKey(stripeProperties.getSecretKey())
                .build();
        return Session.retrieve(sessionId, requestOptions);
    }
}
