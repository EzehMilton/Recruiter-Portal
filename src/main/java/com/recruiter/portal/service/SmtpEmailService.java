package com.recruiter.portal.service;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.repository.UploadedFileRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
@Profile({"prod", "smtp", "mailtrap"})
public class SmtpEmailService implements EmailService {
    private static final Logger log = LoggerFactory.getLogger(SmtpEmailService.class);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)
            .withZone(ZoneId.systemDefault());

    private final JavaMailSender mailSender;
    private final PortalProperties portalProperties;
    private final StripeProperties stripeProperties;
    private final UploadedFileRepository uploadedFileRepository;

    public SmtpEmailService(JavaMailSender mailSender,
                            PortalProperties portalProperties,
                            StripeProperties stripeProperties,
                            UploadedFileRepository uploadedFileRepository) {
        this.mailSender = mailSender;
        this.portalProperties = portalProperties;
        this.stripeProperties = stripeProperties;
        this.uploadedFileRepository = uploadedFileRepository;
    }

    @Override
    public void sendSubmissionReceivedToAdmin(Submission submission) {
        String adminAddress = portalProperties.getEmail().getAdminAddress();
        if (!StringUtils.hasText(adminAddress)) {
            log.warn("Admin notification email skipped for {} because PORTAL_ADMIN_EMAIL is not configured.", submission.getReference());
            return;
        }
        send(adminAddress,
                "New screening submission - " + submission.getReference(),
                adminNotificationBody(submission));
    }

    @Override
    public void sendSubmissionConfirmationToClient(Submission submission) {
        send(submission.getContactEmail(),
                "We received your screening request - " + submission.getReference(),
                clientConfirmationBody(submission));
    }

    @Override
    public void sendReportsReadyToClient(Submission submission) {
        send(submission.getContactEmail(),
                "Screening Complete - " + submission.getReference(),
                reportsReadyBody(submission));
    }

    @Override
    public void sendPaymentConfirmedToClient(Submission submission) {
        send(submission.getContactEmail(),
                "Payment confirmed - your screening reports are available",
                paymentConfirmedBody(submission));
    }

    @Override
    public boolean isEnabled() {
        return portalProperties.getEmail().isEnabled();
    }

    @Override
    public String deliveryMode() {
        return "SMTP";
    }

    private void send(String to, String subject, String body) {
        if (!portalProperties.getEmail().isEnabled()) {
            log.warn("Email disabled. Skipping transactional email '{}' to {}.", subject, to);
            return;
        }
        if (!StringUtils.hasText(to)) {
            log.warn("Email skipped because recipient is missing for subject '{}'.", subject);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(portalProperties.getEmail().getFromAddress(), portalProperties.getEmail().getFromName());
            helper.setTo(to);
            helper.setSubject(subject);
            if (StringUtils.hasText(portalProperties.getEmail().getReplyTo())) {
                helper.setReplyTo(portalProperties.getEmail().getReplyTo());
            }
            helper.setText(body, false);
            mailSender.send(message);
            log.info("Transactional email sent: '{}' to {}.", subject, to);
        } catch (MailException | MessagingException | UnsupportedEncodingException ex) {
            log.error("Transactional email failed: '{}' to {}.", subject, to, ex);
        }
    }

    private String adminNotificationBody(Submission submission) {
        return """
                New screening submission received.

                Reference: %s
                Company: %s
                Contact: %s
                Contact email: %s
                Vacancy: %s
                Package: %s
                Shortlist size: %s
                Industry: %s
                Created: %s

                Admin link:
                %s/admin/submissions/%s
                """.formatted(
                submission.getReference(),
                value(submission.getCompanyName()),
                value(submission.getContactName()),
                value(submission.getContactEmail()),
                value(submission.getVacancyTitle()),
                submission.getPackageType().getDisplayName(),
                submission.getShortlistSize(),
                value(submission.getIndustry()),
                DATE_TIME.format(submission.getCreatedAt()),
                baseUrl(),
                submission.getId());
    }

    private String clientConfirmationBody(Submission submission) {
        String greetingName = StringUtils.hasText(submission.getContactName())
                ? submission.getContactName()
                : "there";
        return """
                Hello %s,

                Your screening request has been received.

                Reference: %s
                Vacancy: %s
                Package: %s

                We will review the vacancy and candidate files, then notify you when the reports are ready.
                Expected review window: %s

                Thank you,
                Recruiter Screening
                """.formatted(
                greetingName,
                submission.getReference(),
                value(submission.getVacancyTitle()),
                submission.getPackageType().getDisplayName(),
                deliveryExpectation(submission));
    }

    private String reportsReadyBody(Submission submission) {
        return """
                Screening Complete

                Vacancy: %s

                Reference: %s

                Package: %s

                %s

                Completed: %s

                Status: Ready for download

                Payment Required: %s

                After payment, you'll be able to download the screening reports prepared for this vacancy.

                Open the secure link below to complete payment and access your reports:
                %s/reports/%s
                """.formatted(
                value(submission.getVacancyTitle()),
                submission.getReference(),
                submission.getPackageType().getDisplayName(),
                reportsPrepared(submission),
                DATE.format(submission.getUpdatedAt() != null ? submission.getUpdatedAt() : submission.getCreatedAt()),
                paymentRequired(submission),
                baseUrl(),
                submission.getAccessToken());
    }

    private String paymentConfirmedBody(Submission submission) {
        return """
                Payment confirmed.

                You can now download your screening reports using the secure link below:
                %s/reports/%s

                Thank you,
                Recruiter Screening
                """.formatted(baseUrl(), submission.getAccessToken());
    }

    private String deliveryExpectation(Submission submission) {
        return switch (submission.getPackageType()) {
            case QUICK, STANDARD -> "Within 24 hours.";
            case PREMIUM -> "Same-day handling where available.";
            case CUSTOM -> "Priority delivery where agreed.";
        };
    }

    private String baseUrl() {
        return portalProperties.getPublicBaseUrl().replaceAll("/+$", "");
    }

    private String value(String value) {
        return StringUtils.hasText(value) ? value : "Not provided";
    }

    private String reportsPrepared(Submission submission) {
        long reportCount = uploadedFileRepository.countBySubmissionIdAndFileCategory(submission.getId(), FileCategory.GENERATED_REPORT);
        if (reportCount <= 1) {
            return """
                    Reports prepared:

                    Screening Summary Report (No candidate shortlisted)""";
        }

        long shortlistedCandidates = reportCount - 1;
        String candidateLabel = shortlistedCandidates == 1 ? "candidate" : "candidates";
        return """
                Reports prepared:

                Screening Summary Report
                Candidate Assessment Reports (%s %s shortlisted)
                Interview Support Materials""".formatted(shortlistedCandidates, candidateLabel);
    }

    private String paymentRequired(Submission submission) {
        BigDecimal amount = BigDecimal.valueOf(stripeProperties.amountFor(submission.getPackageType()))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.UNNECESSARY)
                .stripTrailingZeros();
        return currencySymbol(stripeProperties.getCurrency()) + amount.toPlainString() + " " + stripeProperties.getCurrency().toUpperCase(Locale.UK);
    }

    private String currencySymbol(String currency) {
        return "gbp".equalsIgnoreCase(currency) ? "£" : "";
    }
}
