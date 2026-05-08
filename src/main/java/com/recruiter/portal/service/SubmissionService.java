package com.recruiter.portal.service;

import com.recruiter.portal.dto.SubmissionForm;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.enums.SubmissionStatus;
import com.recruiter.portal.repository.SubmissionRepository;
import com.recruiter.portal.repository.UploadedFileRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

@Service
public class SubmissionService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final SubmissionRepository submissionRepository;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;
    private final EmailService emailService;

    public SubmissionService(SubmissionRepository submissionRepository,
                             UploadedFileRepository uploadedFileRepository,
                             FileStorageService fileStorageService,
                             EmailService emailService) {
        this.submissionRepository = submissionRepository;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
        this.emailService = emailService;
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
        emailService.sendSubmissionReceivedToAdmin(submission);
        emailService.sendSubmissionConfirmationToClient(submission);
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

    @Transactional
    public void updateStatus(Long id, SubmissionStatus status) {
        Submission submission = require(id);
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
        submission.setPaymentStatus(PaymentStatus.PAID);
        submission.setStatus(SubmissionStatus.COMPLETED);
    }

    @Transactional
    public void updatePaymentLink(Long id, String stripePaymentLink) {
        require(id).setStripePaymentLink(trim(stripePaymentLink));
    }

    @Transactional
    public void uploadReport(Long id, MultipartFile report) throws IOException {
        Submission submission = require(id);
        saveFile(submission, report, FileCategory.GENERATED_REPORT);
        submission.setStatus(SubmissionStatus.REPORTS_READY);
        if (submission.getPaymentStatus() == PaymentStatus.NOT_REQUIRED_YET) {
            submission.setPaymentStatus(PaymentStatus.PAYMENT_PENDING);
        }
    }

    public void sendReportsReady(Long id) {
        emailService.sendReportsReadyToClient(require(id));
    }

    private void saveFile(Submission submission, MultipartFile file, FileCategory category) throws IOException {
        UploadedFile uploadedFile = fileStorageService.store(submission, file, category);
        uploadedFileRepository.save(uploadedFile);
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
