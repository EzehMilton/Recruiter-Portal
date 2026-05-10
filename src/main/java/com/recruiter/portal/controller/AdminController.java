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
    private final SubmissionService submissionService;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;
    private final EmailService emailService;

    public AdminController(SubmissionService submissionService,
                           UploadedFileRepository uploadedFileRepository,
                           FileStorageService fileStorageService,
                           EmailService emailService) {
        this.submissionService = submissionService;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
        this.emailService = emailService;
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

    @GetMapping("/admin/submissions/{id}")
    public String detail(@PathVariable Long id, Model model) {
        Submission submission = submissionService.require(id);
        Duration deadlineWindow = submission.getPackageType() == PackageType.CUSTOM
                ? Duration.ofHours(1)
                : Duration.ofHours(24);
        model.addAttribute("submission", submission);
        model.addAttribute("submissionDeadline", submission.getCreatedAt().plus(deadlineWindow));
        model.addAttribute("files", submissionService.files(id));
        model.addAttribute("incomingFiles", submissionService.files(id, FileCategory.CV));
        model.addAttribute("reportFiles", submissionService.files(id, FileCategory.GENERATED_REPORT));
        model.addAttribute("statuses", SubmissionStatus.values());
        model.addAttribute("paymentStatuses", PaymentStatus.values());
        model.addAttribute("emailEnabled", emailService.isEnabled());
        model.addAttribute("emailMode", emailService.deliveryMode());
        return "admin-submission-detail";
    }

    @PostMapping("/admin/submissions/{id}/status")
    public String updateStatus(@PathVariable Long id, @RequestParam SubmissionStatus status) {
        submissionService.updateStatus(id, status);
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/payment-link")
    public String updatePaymentLink(@PathVariable Long id, @RequestParam(required = false) String stripePaymentLink) {
        submissionService.updatePaymentLink(id, stripePaymentLink);
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/mark-paid")
    public String markPaid(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        submissionService.markPaid(id);
        redirectAttributes.addFlashAttribute("paymentMessage", "Submission marked paid manually.");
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
        submissionService.uploadReport(id, reportFile);
        redirectAttributes.addFlashAttribute("reportUploadSuccess", "Report uploaded successfully.");
        return "redirect:/admin/submissions/" + id;
    }

    @PostMapping("/admin/submissions/{id}/send-report-ready")
    public String sendReportReady(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        submissionService.sendReportsReady(id);
        if (emailService.isEnabled()) {
            redirectAttributes.addFlashAttribute("emailMessage", "Reports ready email queued for delivery.");
        } else {
            redirectAttributes.addFlashAttribute("emailWarning", "Email is disabled. Copy the report link and notify the client manually.");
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
}
