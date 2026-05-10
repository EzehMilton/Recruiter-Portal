package com.recruiter.portal.service;

import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PaymentStatus;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StripeWebhookServiceTest {

    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final StripeWebhookService service = new StripeWebhookService(new StripeProperties(), submissionService);

    @Test
    void paidCheckoutSessionMarksSubmissionPaidFromStripe() {
        Submission submission = submission(PaymentStatus.PAYMENT_PENDING);
        when(submissionService.require(42L)).thenReturn(submission);

        service.handleCheckoutCompleted(paidSession());

        verify(submissionService).markPaidFromStripe(42L, "cs_test_123", "pi_123", 9900L, "gbp");
    }

    @Test
    void duplicatePaidCheckoutSessionIsIgnoredWhenAlreadyPaid() {
        Submission submission = submission(PaymentStatus.PAID);
        when(submissionService.require(42L)).thenReturn(submission);

        service.handleCheckoutCompleted(paidSession());

        verify(submissionService, never()).markPaidFromStripe(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void unpaidCheckoutSessionDoesNotUnlockReports() {
        Session session = paidSession();
        session.setPaymentStatus("unpaid");

        service.handleCheckoutCompleted(session);

        verify(submissionService, never()).markPaidFromStripe(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString());
    }

    private Session paidSession() {
        Session session = new Session();
        session.setId("cs_test_123");
        session.setPaymentIntent("pi_123");
        session.setPaymentStatus("paid");
        session.setAmountTotal(9900L);
        session.setCurrency("gbp");
        session.setMetadata(Map.of(
                "submissionId", "42",
                "submissionReference", "SUB-123"
        ));
        return session;
    }

    private Submission submission(PaymentStatus paymentStatus) {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", 42L);
        submission.setReference("SUB-123");
        submission.setPaymentStatus(paymentStatus);
        return submission;
    }
}
