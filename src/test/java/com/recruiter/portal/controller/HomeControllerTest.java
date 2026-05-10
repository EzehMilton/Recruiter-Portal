package com.recruiter.portal.controller;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.dto.SubmissionForm;
import com.recruiter.portal.enums.PackageType;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HomeControllerTest {

    private final PortalProperties portalProperties = new PortalProperties();
    private final HomeController controller = new HomeController(null, portalProperties);

    @Test
    void homeShowsPortalLandingPage() {
        assertThat(controller.home()).isEqualTo("index");
    }

    @Test
    void exampleScreeningReportShowsSampleReportPage() {
        assertThat(controller.exampleScreeningReport()).isEqualTo("example-screening-report");
    }

    @Test
    void exampleCandidateReportShowsSampleCandidatePage() {
        assertThat(controller.exampleCandidateReport()).isEqualTo("example-candidate-report-joe-bloggs");
    }

    @Test
    void submitRejectsUnsupportedCvFiles() throws Exception {
        SubmissionForm form = validForm();
        form.setCvFiles(List.of(new MockMultipartFile("cvFiles", "candidate.txt", "text/plain", "x".getBytes())));
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "submissionForm");

        String view = controller.submit(form, errors, new ExtendedModelMap());

        assertThat(view).isEqualTo("submit");
        assertThat(errors.hasFieldErrors("cvFiles")).isTrue();
    }

    @Test
    void submitRejectsInvalidShortlistSize() throws Exception {
        SubmissionForm form = validForm();
        form.setShortlistSize(7);
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "submissionForm");

        String view = controller.submit(form, errors, new ExtendedModelMap());

        assertThat(view).isEqualTo("submit");
        assertThat(errors.hasFieldErrors("shortlistSize")).isTrue();
    }

    @Test
    void submitRejectsTooManySeparateCvFiles() throws Exception {
        portalProperties.setMaxSeparateCvFiles(2);
        SubmissionForm form = validForm();
        form.setCvFiles(List.of(
                new MockMultipartFile("cvFiles", "candidate-1.pdf", "application/pdf", "x".getBytes()),
                new MockMultipartFile("cvFiles", "candidate-2.pdf", "application/pdf", "x".getBytes()),
                new MockMultipartFile("cvFiles", "candidate-3.pdf", "application/pdf", "x".getBytes())
        ));
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "submissionForm");

        String view = controller.submit(form, errors, new ExtendedModelMap());

        assertThat(view).isEqualTo("submit");
        assertThat(errors.hasFieldErrors("cvFiles")).isTrue();
        assertThat(errors.getFieldError("cvFiles").getDefaultMessage()).contains("Upload up to 2 separate CV files");
    }

    @Test
    void submitRejectsTooManySeparateCvFilesForPremiumPackage() throws Exception {
        portalProperties.setMaxSeparateCvFiles(2);
        SubmissionForm form = validForm();
        form.setPackageType(PackageType.PREMIUM);
        form.setShortlistSize(10);
        form.setCvFiles(List.of(
                new MockMultipartFile("cvFiles", "candidate-1.pdf", "application/pdf", "x".getBytes()),
                new MockMultipartFile("cvFiles", "candidate-2.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "x".getBytes()),
                new MockMultipartFile("cvFiles", "candidate-3.pdf", "application/pdf", "x".getBytes())
        ));
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "submissionForm");

        String view = controller.submit(form, errors, new ExtendedModelMap());

        assertThat(view).isEqualTo("submit");
        assertThat(errors.hasFieldErrors("cvFiles")).isTrue();
    }

    @Test
    void submitAllowsZipWhenSeparateCvFileLimitWouldOtherwiseBeExceeded() throws Exception {
        portalProperties.setMaxSeparateCvFiles(2);
        SubmissionForm form = validForm();
        form.setCvFiles(List.of(
                new MockMultipartFile("cvFiles", "candidate-batch.zip", "application/zip", "x".getBytes())
        ));
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "submissionForm");

        ReflectionTestUtils.invokeMethod(controller, "validateUploads", form, errors);

        assertThat(errors.hasFieldErrors("cvFiles")).isFalse();
    }

    private SubmissionForm validForm() {
        SubmissionForm form = new SubmissionForm();
        form.setPackageType(PackageType.STANDARD);
        form.setCompanyName("Acme");
        form.setContactName("Sarah Johnson");
        form.setContactEmail("client@example.com");
        form.setVacancyTitle("Engineer");
        form.setIndustry("Technology");
        form.setJobDescriptionText("Build things");
        form.setShortlistSize(5);
        form.setConsentAccepted(true);
        form.setCvFiles(List.of(new MockMultipartFile("cvFiles", "candidate.pdf", "application/pdf", "x".getBytes())));
        return form;
    }
}
