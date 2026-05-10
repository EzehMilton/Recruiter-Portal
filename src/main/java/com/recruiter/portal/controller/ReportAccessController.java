package com.recruiter.portal.controller;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.repository.UploadedFileRepository;
import com.recruiter.portal.service.CheckoutNotAvailableException;
import com.recruiter.portal.service.FileStorageService;
import com.recruiter.portal.service.SubmissionService;
import com.recruiter.portal.service.StripeCheckoutService;
import com.stripe.exception.StripeException;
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
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.NoSuchElementException;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Controller
public class ReportAccessController {
    private final SubmissionService submissionService;
    private final UploadedFileRepository uploadedFileRepository;
    private final FileStorageService fileStorageService;
    private final StripeCheckoutService stripeCheckoutService;

    public ReportAccessController(SubmissionService submissionService,
                                  UploadedFileRepository uploadedFileRepository,
                                  FileStorageService fileStorageService,
                                  StripeCheckoutService stripeCheckoutService) {
        this.submissionService = submissionService;
        this.uploadedFileRepository = uploadedFileRepository;
        this.fileStorageService = fileStorageService;
        this.stripeCheckoutService = stripeCheckoutService;
    }

    @GetMapping("/reports/{accessToken}")
    public String reportAccess(@PathVariable String accessToken,
                               @RequestParam(required = false) String payment,
                               Model model) {
        Submission submission = requireSubmissionByToken(accessToken);
        long amountPence = stripeCheckoutService.amountFor(submission);
        model.addAttribute("submission", submission);
        model.addAttribute("reportFiles", submissionService.files(submission.getId(), FileCategory.GENERATED_REPORT));
        model.addAttribute("hasReports", submissionService.hasGeneratedReports(submission.getId()));
        model.addAttribute("paymentAmount", formatAmount(amountPence, stripeCheckoutService.currency()));
        model.addAttribute("paymentSuccess", "success".equals(payment));
        model.addAttribute("paymentCancelled", "cancelled".equals(payment));
        return "reports-access";
    }

    @PostMapping("/reports/{accessToken}/checkout")
    public String checkout(@PathVariable String accessToken, RedirectAttributes redirectAttributes) {
        Submission submission = requireSubmissionByToken(accessToken);
        if (submission.getPaymentStatus() == PaymentStatus.PAID) {
            return "redirect:/reports/" + accessToken;
        }
        try {
            StripeCheckoutService.CheckoutSessionResult session = stripeCheckoutService.createCheckoutSession(submission);
            return "redirect:" + session.url();
        } catch (CheckoutNotAvailableException ex) {
            redirectAttributes.addFlashAttribute("checkoutError", ex.getMessage());
            return "redirect:/reports/" + accessToken;
        } catch (StripeException ex) {
            redirectAttributes.addFlashAttribute("checkoutError", "Stripe checkout could not be started. Please try again in a moment.");
            return "redirect:/reports/" + accessToken;
        }
    }

    @GetMapping("/reports/{accessToken}/files/{fileId}")
    public ResponseEntity<Resource> downloadReport(@PathVariable String accessToken, @PathVariable Long fileId) {
        Submission submission = requireSubmissionByToken(accessToken);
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

    private String formatAmount(long amountPence, String currency) {
        return String.format(Locale.UK, "%s %.2f", currency, amountPence / 100.0);
    }

    private Submission requireSubmissionByToken(String accessToken) {
        try {
            return submissionService.requireByToken(accessToken);
        } catch (NoSuchElementException ex) {
            throw new ResponseStatusException(NOT_FOUND, "Report access link was not found.");
        }
    }
}
