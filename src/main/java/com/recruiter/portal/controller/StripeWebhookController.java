package com.recruiter.portal.controller;

import com.recruiter.portal.service.StripeWebhookService;
import com.stripe.exception.SignatureVerificationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StripeWebhookController {
    private static final Logger log = LoggerFactory.getLogger(StripeWebhookController.class);
    private final StripeWebhookService stripeWebhookService;

    public StripeWebhookController(StripeWebhookService stripeWebhookService) {
        this.stripeWebhookService = stripeWebhookService;
    }

    @PostMapping("/webhooks/stripe")
    public ResponseEntity<Void> stripeWebhook(@RequestBody String payload,
                                              @RequestHeader("Stripe-Signature") String signatureHeader) {
        try {
            stripeWebhookService.handleWebhook(payload, signatureHeader);
            return ResponseEntity.ok().build();
        } catch (SignatureVerificationException ex) {
            log.warn("Rejected Stripe webhook because signature verification failed. Check stripe.webhook-secret against the current Stripe CLI whsec value.");
            return ResponseEntity.badRequest().build();
        }
    }
}
