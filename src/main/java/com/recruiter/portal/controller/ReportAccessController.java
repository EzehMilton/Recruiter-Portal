package com.recruiter.portal.controller;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.repository.UploadedFileRepository;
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
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static org.springframework.http.HttpStatus.FORBIDDEN;

@Controller
public class ReportAccessController {
    private final SubmissionService submissionService;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;

    public ReportAccessController(SubmissionService submissionService,
                                  UploadedFileRepository uploadedFileRepository,
                                  FileStorageService fileStorageService) {
        this.submissionService = submissionService;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
    }

    @GetMapping("/reports/{accessToken}")
    public String reportAccess(@PathVariable String accessToken, Model model) {
        Submission submission = submissionService.requireByToken(accessToken);
        model.addAttribute("submission", submission);
        model.addAttribute("reportFiles", submissionService.files(submission.getId(), FileCategory.GENERATED_REPORT));
        return "reports-access";
    }

    @GetMapping("/reports/{accessToken}/files/{fileId}")
    public ResponseEntity<Resource> downloadReport(@PathVariable String accessToken, @PathVariable Long fileId) {
        Submission submission = submissionService.requireByToken(accessToken);
        if (submission.getPaymentStatus() != PaymentStatus.PAID) {
            throw new ResponseStatusException(FORBIDDEN, "Reports are available after payment is marked paid.");
        }
        UploadedFile uploadedFile = uploadedFileRepository
                .findByIdAndSubmissionIdAndFileCategory(fileId, submission.getId(), FileCategory.GENERATED_REPORT)
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Report does not belong to this access link."));
        Resource resource = fileStorageService.loadAsResource(uploadedFile);
        String filename = URLEncoder.encode(uploadedFile.getOriginalFilename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .body(resource);
    }
}
