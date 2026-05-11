package com.recruiter.portal.service;

import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PaymentStatus;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
public class StripeWebhookService {
    private static final Logger log = LoggerFactory.getLogger(StripeWebhookService.class);
    private final StripeProperties stripeProperties;
    private final SubmissionService submissionService;

    public StripeWebhookService(StripeProperties stripeProperties, SubmissionService submissionService) {
        this.stripeProperties = stripeProperties;
        this.submissionService = submissionService;
    }

    public void handleWebhook(String payload, String signatureHeader) throws SignatureVerificationException {
        if (!StringUtils.hasText(stripeProperties.getWebhookSecret())) {
            throw new SignatureVerificationException("Stripe webhook secret is not configured.", signatureHeader);
        }
        Event event = Webhook.constructEvent(payload, signatureHeader, stripeProperties.getWebhookSecret());
        log.info("Received Stripe webhook event {} of type {}", event.getId(), event.getType());
        if (!"checkout.session.completed".equals(event.getType())) {
            return;
        }
        Optional<StripeObject> object = event.getDataObjectDeserializer().getObject();
        StripeObject stripeObject;
        if (object.isPresent()) {
            stripeObject = object.get();
        } else {
            try {
                stripeObject = event.getDataObjectDeserializer().deserializeUnsafe();
            } catch (EventDataObjectDeserializationException ex) {
                log.warn("Unable to deserialize Stripe checkout session event {}", event.getId());
                return;
            }
        }
        if (stripeObject instanceof Session session) {
            handleCheckoutCompleted(session);
        }
    }

    public void handleCheckoutCompleted(Session session) {
        if (!"paid".equals(session.getPaymentStatus())) {
            log.info("Ignoring Stripe checkout session {} because payment status is {}", session.getId(), session.getPaymentStatus());
            return;
        }
        Map<String, String> metadata = session.getMetadata();
        if (metadata == null || !StringUtils.hasText(metadata.get("submissionId"))) {
            log.warn("Ignoring paid Stripe checkout session {} because submission metadata is missing", session.getId());
            return;
        }
        Long submissionId;
        try {
            submissionId = Long.valueOf(metadata.get("submissionId"));
        } catch (NumberFormatException ex) {
            log.warn("Ignoring paid Stripe checkout session {} because submission id metadata is invalid", session.getId());
            return;
        }

        Submission submission;
        try {
            submission = submissionService.require(submissionId);
        } catch (NoSuchElementException ex) {
            log.warn("Ignoring paid Stripe checkout session {} because submission was not found", session.getId());
            return;
        }
        String reference = metadata.get("submissionReference");
        if (StringUtils.hasText(reference) && !reference.equals(submission.getReference())) {
            log.warn("Ignoring paid Stripe checkout session {} because submission reference metadata does not match", session.getId());
            return;
        }
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            return;
        }
        try {
            boolean markedPaid = submissionService.markPaidFromStripe(
                    submissionId,
                    session.getId(),
                    session.getPaymentIntent(),
                    session.getAmountTotal(),
                    session.getCurrency());
            if (markedPaid) {
                log.info("Marked submission {} paid from Stripe checkout session {}", submission.getReference(), session.getId());
            }
        } catch (IllegalStateException ex) {
            log.warn("Ignoring paid Stripe checkout session {}: {}", session.getId(), ex.getMessage());
        }
    }
}
