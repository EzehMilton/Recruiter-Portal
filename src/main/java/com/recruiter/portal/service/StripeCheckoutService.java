package com.recruiter.portal.service;

import com.recruiter.portal.config.AppProperties;
import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PaymentStatus;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class StripeCheckoutService {
    private static final Logger log = LoggerFactory.getLogger(StripeCheckoutService.class);
    private final AppProperties appProperties;
    private final StripeProperties stripeProperties;
    private final SubmissionService submissionService;
    private final StripeSessionClient stripeSessionClient;

    public StripeCheckoutService(AppProperties appProperties,
                                 StripeProperties stripeProperties,
                                 SubmissionService submissionService,
                                 StripeSessionClient stripeSessionClient) {
        this.appProperties = appProperties;
        this.stripeProperties = stripeProperties;
        this.submissionService = submissionService;
        this.stripeSessionClient = stripeSessionClient;
    }

    public CheckoutSessionResult createCheckoutSession(Submission submission) throws StripeException {
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            throw new CheckoutNotAvailableException("Payment is already confirmed for this submission.");
        }
        if (submission.getPaymentStatus() != PaymentStatus.PAYMENT_PENDING) {
            throw new CheckoutNotAvailableException("Payment is not available until reports are ready.");
        }
        if (!submissionService.hasGeneratedReports(submission.getId())) {
            throw new CheckoutNotAvailableException("Reports must be uploaded before payment can be started.");
        }
        if (!isStripeSecretConfigured()) {
            throw new CheckoutNotAvailableException("Stripe checkout is not configured yet. Add your Stripe test secret key in application.yml.");
        }

        long amountPence = stripeProperties.amountFor(submission.getPackageType());
        String currency = stripeProperties.getCurrency().toLowerCase();
        String baseUrl = appProperties.getPublicBaseUrl().replaceAll("/+$", "");
        String successUrl = baseUrl + "/reports/" + submission.getAccessToken() + "?payment=success";
        String cancelUrl = baseUrl + "/reports/" + submission.getAccessToken() + "?payment=cancelled";

        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .addPaymentMethodType(SessionCreateParams.PaymentMethodType.CARD)
                .setCustomerEmail(submission.getContactEmail())
                .setClientReferenceId(submission.getReference())
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .putMetadata("submissionId", String.valueOf(submission.getId()))
                .putMetadata("submissionReference", submission.getReference())
                .putMetadata("accessToken", submission.getAccessToken())
                .putMetadata("packageType", submission.getPackageType().name())
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency(currency)
                                .setUnitAmount(amountPence)
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName(productName(submission))
                                        .build())
                                .build())
                        .build())
                .build();

        Session session = stripeSessionClient.create(params, "checkout-" + submission.getReference());
        submissionService.recordCheckoutSession(submission.getId(), session.getId());
        return new CheckoutSessionResult(session.getUrl(), amountPence, currency);
    }

    public boolean syncPaidCheckoutSession(Submission submission) throws StripeException {
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            return false;
        }
        if (submission.getPaymentStatus() != PaymentStatus.PAYMENT_PENDING) {
            throw new CheckoutNotAvailableException("Stripe payment sync is available only when payment is pending.");
        }
        if (!submissionService.hasGeneratedReports(submission.getId())) {
            throw new CheckoutNotAvailableException("Reports must be uploaded before Stripe payment can be synced.");
        }
        if (!StringUtils.hasText(submission.getStripeCheckoutSessionId())) {
            throw new CheckoutNotAvailableException("No Stripe Checkout Session has been created for this submission yet.");
        }
        if (!isStripeSecretConfigured()) {
            throw new CheckoutNotAvailableException("Stripe checkout is not configured yet. Add your Stripe test secret key in application.yml.");
        }

        Session session = stripeSessionClient.retrieve(submission.getStripeCheckoutSessionId());
        log.info("Stripe checkout session retrieved for sync: reference={}, sessionId={}, paymentStatus={}, amountTotal={}, currency={}",
                submission.getReference(), session.getId(), session.getPaymentStatus(), session.getAmountTotal(), session.getCurrency());
        if (!"paid".equals(session.getPaymentStatus())) {
            throw new CheckoutNotAvailableException("Stripe has not marked this Checkout Session as paid yet.");
        }
        return submissionService.markPaidFromStripe(
                submission.getId(),
                session.getId(),
                session.getPaymentIntent(),
                session.getAmountTotal(),
                session.getCurrency());
    }

    public long amountFor(Submission submission) {
        return stripeProperties.amountFor(submission.getPackageType());
    }

    public String currency() {
        return stripeProperties.getCurrency().toUpperCase();
    }

    private String productName(Submission submission) {
        return submission.getPackageType().getDisplayName() + " - " + submission.getVacancyTitle();
    }

    private boolean isStripeSecretConfigured() {
        String secretKey = stripeProperties.getSecretKey();
        return StringUtils.hasText(secretKey)
                && !secretKey.contains("replace_with")
                && secretKey.startsWith("sk_");
    }

    public record CheckoutSessionResult(String url, long amountPence, String currency) {
    }
}
