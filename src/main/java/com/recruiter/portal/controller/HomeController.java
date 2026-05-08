package com.recruiter.portal.controller;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.dto.SubmissionForm;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PackageType;
import com.recruiter.portal.service.SubmissionService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Controller
public class HomeController {
    private static final Set<String> JD_EXTENSIONS = Set.of("pdf", "doc", "docx");
    private static final Set<String> CV_EXTENSIONS = Set.of("pdf", "doc", "docx", "zip");
    private final SubmissionService submissionService;
    private final PortalProperties portalProperties;

    public HomeController(SubmissionService submissionService, PortalProperties portalProperties) {
        this.submissionService = submissionService;
        this.portalProperties = portalProperties;
    }

    @ModelAttribute("packageTypes")
    public PackageType[] packageTypes() {
        return PackageType.values();
    }

    @ModelAttribute("maxSeparateCvFiles")
    public int maxSeparateCvFiles() {
        return portalProperties.getMaxSeparateCvFiles();
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/pricing")
    public String pricing() {
        return "pricing";
    }

    @GetMapping("/example-screening-report.html")
    public String exampleScreeningReport() {
        return "example-screening-report";
    }

    @GetMapping("/example-candidate-report-joe-bloggs.html")
    public String exampleCandidateReport() {
        return "example-candidate-report-joe-bloggs";
    }

    @GetMapping("/submit")
    public String submit(Model model) {
        if (!model.containsAttribute("submissionForm")) {
            SubmissionForm form = new SubmissionForm();
            form.setShortlistSize(5);
            model.addAttribute("submissionForm", form);
        }
        return "submit";
    }

    @PostMapping("/submit")
    public String submit(@Valid @ModelAttribute SubmissionForm submissionForm,
                         BindingResult bindingResult,
                         Model model) throws IOException {
        validateUploads(submissionForm, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("submissionForm", submissionForm);
            return "submit";
        }
        Submission submission = submissionService.create(submissionForm);
        return "redirect:/submission/success/" + submission.getReference();
    }

    @GetMapping("/submission/success/{reference}")
    public String success(@org.springframework.web.bind.annotation.PathVariable String reference, Model model) {
        model.addAttribute("reference", reference);
        return "submission-success";
    }

    private void validateUploads(SubmissionForm form, BindingResult bindingResult) {
        if (form.getShortlistSize() != null && !List.of(3, 5, 10).contains(form.getShortlistSize())) {
            bindingResult.rejectValue("shortlistSize", "shortlistSize.invalid", "Choose a shortlist size of 3, 5, or 10.");
        }
        if (form.getJobDescriptionFile() != null && !form.getJobDescriptionFile().isEmpty()
                && !hasExtension(form.getJobDescriptionFile(), JD_EXTENSIONS)) {
            bindingResult.rejectValue("jobDescriptionFile", "jobDescriptionFile.invalid", "Upload a PDF, DOC, or DOCX job description.");
        }
        if (form.getCvFiles() == null || form.getCvFiles().stream().noneMatch(file -> file != null && !file.isEmpty())) {
            bindingResult.rejectValue("cvFiles", "cvFiles.required", "Upload at least one CV file, or a ZIP for larger batches.");
            return;
        }
        long cvFileCount = form.getCvFiles().stream()
                .filter(file -> file != null && !file.isEmpty())
                .count();
        if (cvFileCount > portalProperties.getMaxSeparateCvFiles()) {
            bindingResult.rejectValue(
                    "cvFiles",
                    "cvFiles.tooMany",
                    "Upload up to " + portalProperties.getMaxSeparateCvFiles()
                            + " separate CV files. Zip larger batches before uploading.");
            return;
        }
        for (MultipartFile file : form.getCvFiles()) {
            if (file != null && !file.isEmpty() && !hasExtension(file, CV_EXTENSIONS)) {
                bindingResult.rejectValue("cvFiles", "cvFiles.invalid", "CV uploads must be PDF, DOC, DOCX, or ZIP files.");
                return;
            }
        }
    }

    private boolean hasExtension(MultipartFile file, Set<String> allowed) {
        String filename = file.getOriginalFilename();
        if (filename == null) {
            return false;
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return false;
        }
        return allowed.contains(filename.substring(dot + 1).toLowerCase(Locale.ROOT));
    }
}
