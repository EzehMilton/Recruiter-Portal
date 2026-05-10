package com.recruiter.portal.service;

import com.recruiter.portal.config.AppProperties;
import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PaymentStatus;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class StripeCheckoutService {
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
        if (!StringUtils.hasText(stripeProperties.getSecretKey())) {
            throw new CheckoutNotAvailableException("Stripe checkout is not configured yet.");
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

    public long amountFor(Submission submission) {
        return stripeProperties.amountFor(submission.getPackageType());
    }

    public String currency() {
        return stripeProperties.getCurrency().toUpperCase();
    }

    private String productName(Submission submission) {
        return submission.getPackageType().getDisplayName() + " - " + submission.getVacancyTitle();
    }

    public record CheckoutSessionResult(String url, long amountPence, String currency) {
    }
}
