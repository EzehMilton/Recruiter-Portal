package com.recruiter.portal.controller;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PackageType;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.enums.SubmissionStatus;
import com.recruiter.portal.repository.UploadedFileRepository;
import com.recruiter.portal.service.EmailService;
import com.recruiter.portal.service.FileStorageService;
import com.recruiter.portal.service.SubmissionService;
import com.recruiter.portal.service.CheckoutNotAvailableException;
import com.recruiter.portal.service.StripeCheckoutService;
import com.stripe.exception.StripeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Controller
public class AdminController {
    private static final Logger log = LoggerFactory.getLogger(AdminController.class);
    private final SubmissionService submissionService;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;
    private final EmailService emailService;
    private final StripeCheckoutService stripeCheckoutService;

    public AdminController(SubmissionService submissionService,
                           UploadedFileRepository uploadedFileRepository,
                           FileStorageService fileStorageService,
                           EmailService emailService,
                           StripeCheckoutService stripeCheckoutService) {
        this.submissionService = submissionService;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
        this.emailService = emailService;
        this.stripeCheckoutService = stripeCheckoutService;
    }

    @GetMapping("/admin/login")
    public String login() {
        return "admin-login";
    }

    @GetMapping("/admin")
    public String adminHome() {
        return "redirect:/admin/submissions";
    }

    @GetMapping("/admin/submissions")
    public String submissions(Model model) {
        model.addAttribute("submissions", submissionService.findAll());
        return "admin-submissions";
    }

    @GetMapping("/admin/submissions/statuses")
    @ResponseBody
    public List<SubmissionStatusSnapshot> submissionStatuses() {
        return submissionService.findAll().stream()
                .map(submission -> new SubmissionStatusSnapshot(
                        submission.getId(),
                        submission.getStatus().name(),
                        submission.getPaymentStatus().name()))
                .toList();
    }

    @GetMapping("/admin/submissions/{id}")
    public String detail(@PathVariable Long id, Model model) {
        Submission submission = submissionService.require(id);
        Duration deadlineWindow = submission.getPackageType() == PackageType.CUSTOM
                ? Duration.ofHours(1)
                : Duration.ofHours(24);
        List<UploadedFile> incomingFiles = submissionService.files(id, FileCategory.CV);
        List<UploadedFile> reportFiles = submissionService.files(id, FileCategory.GENERATED_REPORT);
        boolean hasGeneratedReports = !reportFiles.isEmpty();
        boolean paymentPending = submission.getPaymentStatus() == PaymentStatus.PAYMENT_PENDING;
        boolean paid = submission.getPaymentStatus() == PaymentStatus.PAID;
        boolean canStartReview = submission.getStatus() == SubmissionStatus.SUBMITTED;
        boolean canStartProcessing = submission.getStatus() == SubmissionStatus.REVIEWING;
        boolean canUploadReport = !paid && (submission.getStatus() == SubmissionStatus.PROCESSING
                || submission.getStatus() == SubmissionStatus.REPORTS_READY
                || submission.getStatus() == SubmissionStatus.PAYMENT_PENDING);
        boolean canNotifyClient = hasGeneratedReports && paymentPending && !paid;
        boolean canManualPaymentFallback = hasGeneratedReports && paymentPending && !paid;
        boolean canSyncStripePayment = canManualPaymentFallback && submission.getStripeCheckoutSessionId() != null;
        model.addAttribute("submission", submission);
        model.addAttribute("submissionDeadline", submission.getCreatedAt().plus(deadlineWindow));
        model.addAttribute("files", submissionService.files(id));
        model.addAttribute("incomingFiles", incomingFiles);
        model.addAttribute("reportFiles", reportFiles);
        model.addAttribute("hasIncomingFiles", !incomingFiles.isEmpty());
        model.addAttribute("hasGeneratedReports", hasGeneratedReports);
        model.addAttribute("canStartReview", canStartReview);
        model.addAttribute("canStartProcessing", canStartProcessing);
        model.addAttribute("canUploadReport", canUploadReport);
        model.addAttribute("canNotifyClient", canNotifyClient);
        model.addAttribute("canManualPaymentFallback", canManualPaymentFallback);
        model.addAttribute("canSyncStripePayment", canSyncStripePayment);
        model.addAttribute("statuses", SubmissionStatus.values());
        model.addAttribute("paymentStatuses", PaymentStatus.values());
        model.addAttribute("emailEnabled", emailService.isEnabled());
        model.addAttribute("emailMode", emailService.deliveryMode());
        return "admin-submission-detail";
    }

    @PostMapping("/admin/submissions/{id}/status")
    public String updateStatus(@PathVariable Long id,
                               @RequestParam SubmissionStatus status,
                               RedirectAttributes redirectAttributes) {
        try {
            submissionService.updateStatus(id, status);
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("statusWarning", ex.getMessage());
        }
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/payment-link")
    public String updatePaymentLink(@PathVariable Long id, @RequestParam(required = false) String stripePaymentLink) {
        submissionService.updatePaymentLink(id, stripePaymentLink);
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/mark-paid")
    public String markPaid(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            submissionService.markPaid(id);
            redirectAttributes.addFlashAttribute("paymentMessage", "Submission marked paid manually.");
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("paymentWarning", ex.getMessage());
        }
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/sync-stripe-payment")
    public String syncStripePayment(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        Submission submission = submissionService.require(id);
        log.info("Admin requested Stripe payment sync: reference={}, paymentStatus={}, checkoutSessionId={}",
                submission.getReference(), submission.getPaymentStatus(), submission.getStripeCheckoutSessionId());
        try {
            boolean markedPaid = stripeCheckoutService.syncPaidCheckoutSession(submission);
            if (markedPaid) {
                redirectAttributes.addFlashAttribute("paymentMessage", "Stripe payment confirmed and reports unlocked.");
            } else {
                redirectAttributes.addFlashAttribute("paymentMessage", "Payment was already confirmed.");
            }
        } catch (CheckoutNotAvailableException ex) {
            log.warn("Admin Stripe payment sync unavailable: reference={}, reason={}", submission.getReference(), ex.getMessage());
            redirectAttributes.addFlashAttribute("paymentWarning", ex.getMessage());
        } catch (StripeException ex) {
            log.error("Admin Stripe payment sync failed: reference={}", submission.getReference(), ex);
            redirectAttributes.addFlashAttribute("paymentWarning", "Stripe payment could not be checked. Confirm Stripe configuration and try again.");
        }
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/reports")
    public String uploadReport(@PathVariable Long id,
                               @RequestParam(required = false) MultipartFile reportFile,
                               RedirectAttributes redirectAttributes) throws IOException {
        if (reportFile == null || reportFile.isEmpty()) {
            redirectAttributes.addFlashAttribute("reportUploadError", "Choose a PDF or CSV report file before uploading.");
            return "redirect:/admin/submissions/" + id;
        }
        try {
            submissionService.uploadReport(id, reportFile);
            redirectAttributes.addFlashAttribute("reportUploadSuccess", "Report uploaded successfully.");
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("reportUploadError", ex.getMessage());
        }
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/send-report-ready")
    public String sendReportReady(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            submissionService.sendReportsReady(id);
            if (emailService.isEnabled()) {
                redirectAttributes.addFlashAttribute("emailMessage", "Reports ready email queued for delivery.");
            } else {
                redirectAttributes.addFlashAttribute("emailWarning", "Email is disabled. Copy the report link and notify the client manually.");
            }
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("emailWarning", ex.getMessage());
        }
        return "redirect:/admin/submissions/" + id;
    }

    @GetMapping("/admin/files/{fileId}/download")
    public ResponseEntity<Resource> downloadFile(@PathVariable Long fileId) {
        UploadedFile uploadedFile = uploadedFileRepository.findById(fileId).orElseThrow();
        return fileResponse(uploadedFile);
    }

    @GetMapping("/admin/submissions/{id}/incoming.zip")
    public void downloadIncomingZip(@PathVariable Long id, HttpServletResponse response) throws IOException {
        Submission submission = submissionService.require(id);
        List<UploadedFile> files = submissionService.files(id, FileCategory.CV);
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + submission.getReference() + "-incoming.zip\"");
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
            for (UploadedFile file : files) {
                zip.putNextEntry(new ZipEntry(file.getOriginalFilename()));
                Files.copy(fileStorageService.resolve(file), zip);
                zip.closeEntry();
            }
        }
    }

    private ResponseEntity<Resource> fileResponse(UploadedFile uploadedFile) {
        Resource resource = fileStorageService.loadAsResource(uploadedFile);
        String filename = URLEncoder.encode(uploadedFile.getOriginalFilename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .body(resource);
    }

    public record SubmissionStatusSnapshot(Long id, String status, String paymentStatus) {
    }
}
