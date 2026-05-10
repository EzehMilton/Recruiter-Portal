package com.recruiter.portal.service;

import com.recruiter.portal.config.AppProperties;
import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PackageType;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.enums.SubmissionStatus;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StripeCheckoutServiceTest {

    private final AppProperties appProperties = new AppProperties();
    private final StripeProperties stripeProperties = new StripeProperties();
    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final StripeSessionClient stripeSessionClient = mock(StripeSessionClient.class);
    private final StripeCheckoutService service = new StripeCheckoutService(
            appProperties,
            stripeProperties,
            submissionService,
            stripeSessionClient
    );

    @Test
    void createCheckoutSessionBuildsExpectedStripeMetadata() throws Exception {
        appProperties.setPublicBaseUrl("https://example.com/");
        stripeProperties.setSecretKey("sk_test_123");
        AtomicReference<SessionCreateParams> capturedParams = new AtomicReference<>();
        Submission submission = submission();
        when(submissionService.hasGeneratedReports(42L)).thenReturn(true);
        when(stripeSessionClient.create(org.mockito.ArgumentMatchers.any(SessionCreateParams.class), eq("checkout-SUB-123")))
                .thenAnswer(invocation -> {
                    capturedParams.set(invocation.getArgument(0));
                    Session session = new Session();
                    session.setId("cs_test_123");
                    session.setUrl("https://checkout.stripe.com/pay/cs_test_123");
                    return session;
                });

        StripeCheckoutService.CheckoutSessionResult result = service.createCheckoutSession(submission);

        assertThat(result.url()).isEqualTo("https://checkout.stripe.com/pay/cs_test_123");
        SessionCreateParams params = capturedParams.get();
        assertThat(params.getMode()).isEqualTo(SessionCreateParams.Mode.PAYMENT);
        assertThat(params.getCustomerEmail()).isEqualTo("client@example.com");
        assertThat(params.getClientReferenceId()).isEqualTo("SUB-123");
        assertThat(params.getSuccessUrl()).isEqualTo("https://example.com/reports/access-token?payment=success");
        assertThat(params.getCancelUrl()).isEqualTo("https://example.com/reports/access-token?payment=cancelled");
        assertThat(params.getMetadata()).containsEntry("submissionId", "42");
        assertThat(params.getMetadata()).containsEntry("submissionReference", "SUB-123");
        assertThat(params.getMetadata()).containsEntry("accessToken", "access-token");
        assertThat(params.getMetadata()).containsEntry("packageType", "STANDARD");
        assertThat(params.getLineItems().getFirst().getPriceData().getUnitAmount()).isEqualTo(9900L);
        verify(submissionService).recordCheckoutSession(42L, "cs_test_123");
    }

    @Test
    void createCheckoutSessionRejectsSubmissionWithoutGeneratedReports() {
        stripeProperties.setSecretKey("sk_test_123");
        Submission submission = submission();
        when(submissionService.hasGeneratedReports(42L)).thenReturn(false);

        assertThatThrownBy(() -> service.createCheckoutSession(submission))
                .isInstanceOf(CheckoutNotAvailableException.class)
                .hasMessage("Reports must be uploaded before payment can be started.");
    }

    private Submission submission() {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", 42L);
        submission.setReference("SUB-123");
        submission.setAccessToken("access-token");
        submission.setContactEmail("client@example.com");
        submission.setVacancyTitle("Java Developer");
        submission.setPackageType(PackageType.STANDARD);
        submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
        submission.setStatus(SubmissionStatus.REPORTS_READY);
        return submission;
    }
}
