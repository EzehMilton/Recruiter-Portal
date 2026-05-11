package com.recruiter.portal.service;

import com.recruiter.portal.dto.SubmissionForm;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.enums.SubmissionStatus;
import com.recruiter.portal.repository.SubmissionRepository;
import com.recruiter.portal.repository.UploadedFileRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class SubmissionService {
    private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final SubmissionRepository submissionRepository;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher eventPublisher;

    public SubmissionService(SubmissionRepository submissionRepository,
                             UploadedFileRepository uploadedFileRepository,
                             FileStorageService fileStorageService,
                             ApplicationEventPublisher eventPublisher) {
        this.submissionRepository = submissionRepository;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Submission create(SubmissionForm form) throws IOException {
        Submission submission = new Submission();
        submission.setReference(generateReference());
        submission.setAccessToken(generateToken());
        submission.setCompanyName(trim(form.getCompanyName()));
        submission.setContactName(trim(form.getContactName()));
        submission.setContactEmail(trim(form.getContactEmail()));
        submission.setVacancyTitle(trim(form.getVacancyTitle()));
        submission.setIndustry(trim(form.getIndustry()));
        submission.setPackageType(form.getPackageType());
        submission.setJobDescriptionText(trim(form.getJobDescriptionText()));
        submission.setShortlistSize(form.getShortlistSize());
        submission.setAdditionalNotes(trim(form.getAdditionalNotes()));
        submission.setConsentAccepted(form.isConsentAccepted());
        submission.setStatus(SubmissionStatus.SUBMITTED);
        submission.setPaymentStatus(PaymentStatus.NOT_REQUIRED_YET);
        submission = submissionRepository.save(submission);

        if (form.getJobDescriptionFile() != null && !form.getJobDescriptionFile().isEmpty()) {
            saveFile(submission, form.getJobDescriptionFile(), FileCategory.JOB_DESCRIPTION);
        }
        if (form.getCvFiles() != null) {
            for (MultipartFile file : form.getCvFiles()) {
                if (file != null && !file.isEmpty()) {
                    saveFile(submission, file, FileCategory.CV);
                }
            }
        }
        eventPublisher.publishEvent(new SubmissionCreatedEvent(submission.getId()));
        return submission;
    }

    public List<Submission> findAll() {
        return submissionRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    public Submission require(Long id) {
        return submissionRepository.findById(id).orElseThrow();
    }

    public Submission requireByToken(String token) {
        return submissionRepository.findByAccessToken(token).orElseThrow();
    }

    public List<UploadedFile> files(Long submissionId) {
        return uploadedFileRepository.findBySubmissionIdOrderByCreatedAtAsc(submissionId);
    }

    public List<UploadedFile> files(Long submissionId, FileCategory category) {
        return uploadedFileRepository.findBySubmissionIdAndFileCategoryOrderByCreatedAtAsc(submissionId, category);
    }

    public boolean hasGeneratedReports(Long submissionId) {
        return uploadedFileRepository.existsBySubmissionIdAndFileCategory(submissionId, FileCategory.GENERATED_REPORT);
    }

    @Transactional
    public void updateStatus(Long id, SubmissionStatus status) {
        Submission submission = require(id);
        validateStatusTransition(submission, status);
        submission.setStatus(status);
        if (status == SubmissionStatus.PAYMENT_PENDING) {
            submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
        }
        if (status == SubmissionStatus.REPORTS_READY && submission.getPaymentStatus() == PaymentStatus.NOT_REQUIRED_YET) {
            submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
        }
    }

    @Transactional
    public void markPaid(Long id) {
        Submission submission = require(id);
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            return;
        }
        if (!hasGeneratedReports(id) || submission.getPaymentStatus() != PaymentStatus.PAYMENT_PENDING) {
            throw new IllegalStateException("Manual payment override is available only after reports are ready and payment is pending.");
        }
        submission.setPaymentStatus(PaymentStatus.PAID);
        submission.setStatus(SubmissionStatus.COMPLETED);
        submission.setPaidAt(Instant.now());
        eventPublisher.publishEvent(new PaymentConfirmedEvent(submission.getId()));
    }

    @Transactional
    public void recordCheckoutSession(Long id, String checkoutSessionId) {
        Submission submission = require(id);
        submission.setStripeCheckoutSessionId(checkoutSessionId);
        submission.setCheckoutCreatedAt(Instant.now());
        log.info("Recorded Stripe checkout session for submission {}: sessionId={}", submission.getReference(), checkoutSessionId);
    }

    @Transactional
    public boolean markPaidFromStripe(Long id,
                                      String checkoutSessionId,
                                      String paymentIntentId,
                                      Long amountPaidPence,
                                      String currency) {
        Submission submission = require(id);
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            log.info("Stripe paid update ignored because submission is already paid: reference={}, sessionId={}",
                    submission.getReference(), checkoutSessionId);
            return false;
        }
        if (!hasGeneratedReports(id)) {
            throw new IllegalStateException("Cannot mark paid before generated reports are uploaded.");
        }
        submission.setPaymentStatus(PaymentStatus.PAID);
        submission.setStatus(SubmissionStatus.COMPLETED);
        submission.setStripeCheckoutSessionId(checkoutSessionId);
        submission.setStripePaymentIntentId(paymentIntentId);
        submission.setAmountPaidPence(amountPaidPence);
        submission.setCurrency(currency);
        submission.setPaidAt(Instant.now());
        log.info("Submission marked paid from Stripe: reference={}, sessionId={}, paymentIntentId={}, amountPaidPence={}, currency={}",
                submission.getReference(), checkoutSessionId, paymentIntentId, amountPaidPence, currency);
        eventPublisher.publishEvent(new PaymentConfirmedEvent(submission.getId()));
        return true;
    }

    @Transactional
    public void updatePaymentLink(Long id, String stripePaymentLink) {
        require(id).setStripePaymentLink(trim(stripePaymentLink));
    }

    @Transactional
    public void uploadReport(Long id, MultipartFile report) throws IOException {
        Submission submission = require(id);
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalStateException("Reports cannot be uploaded after payment is confirmed.");
        }
        if (submission.getStatus() != SubmissionStatus.PROCESSING
                && submission.getStatus() != SubmissionStatus.REPORTS_READY
                && submission.getStatus() != SubmissionStatus.PAYMENT_PENDING) {
            throw new IllegalStateException("Start screening before uploading generated reports.");
        }
        saveFile(submission, report, FileCategory.GENERATED_REPORT);
        submission.setStatus(SubmissionStatus.REPORTS_READY);
        if (submission.getPaymentStatus() == PaymentStatus.NOT_REQUIRED_YET) {
            submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
        }
    }

    @Transactional
    public void sendReportsReady(Long id) {
        Submission submission = require(id);
        if (!hasGeneratedReports(id) || submission.getPaymentStatus() != PaymentStatus.PAYMENT_PENDING) {
            throw new IllegalStateException("Reports ready email can be sent only after reports are uploaded and payment is pending.");
        }
        eventPublisher.publishEvent(new ReportsReadyEvent(id));
    }

    private void saveFile(Submission submission, MultipartFile file, FileCategory category) throws IOException {
        UploadedFile uploadedFile = fileStorageService.store(submission, file, category);
        uploadedFileRepository.save(uploadedFile);
    }

    private void validateStatusTransition(Submission submission, SubmissionStatus status) {
        switch (status) {
            case REVIEWING -> {
                if (submission.getStatus() != SubmissionStatus.SUBMITTED) {
                    throw new IllegalStateException("Review can only be started from a submitted vacancy.");
                }
            }
            case PROCESSING -> {
                if (submission.getStatus() != SubmissionStatus.REVIEWING) {
                    throw new IllegalStateException("Screening can only be started after review.");
                }
            }
            case REPORTS_READY, PAYMENT_PENDING ->
                    throw new IllegalStateException("Upload a generated report to move the submission to reports ready and payment pending.");
            case COMPLETED ->
                    throw new IllegalStateException("Completion happens after Stripe payment confirmation or the admin payment override.");
            case SUBMITTED ->
                    throw new IllegalStateException("A submission cannot be moved back to submitted.");
            case ARCHIVED -> {
                // Archiving is a terminal manual operation when an archive control is added.
            }
        }
    }

    private String generateReference() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String reference;
        do {
            reference = "SUB-" + date + "-" + randomAlphaNum(6).toUpperCase(Locale.ROOT);
        } while (submissionRepository.existsByReference(reference));
        return reference;
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String randomAlphaNum(int length) {
        byte[] bytes = new byte[length];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).replaceAll("[^A-Za-z0-9]", "A").substring(0, length);
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }
}
