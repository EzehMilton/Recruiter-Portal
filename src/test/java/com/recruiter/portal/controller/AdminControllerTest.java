package com.recruiter.portal.controller;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.enums.SubmissionStatus;
import com.recruiter.portal.repository.UploadedFileRepository;
import com.recruiter.portal.service.EmailService;
import com.recruiter.portal.service.FileStorageService;
import com.recruiter.portal.service.SubmissionService;
import com.recruiter.portal.service.StripeCheckoutService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminControllerTest {

    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final AdminController controller = new AdminController(
            submissionService,
            mock(UploadedFileRepository.class),
            mock(FileStorageService.class),
            mock(EmailService.class),
            mock(StripeCheckoutService.class)
    );

    @Test
    void uploadReportRedirectsWithErrorWhenFileIsEmpty() throws Exception {
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
        MockMultipartFile emptyFile = new MockMultipartFile("reportFile", "", "application/pdf", new byte[0]);

        String view = controller.uploadReport(42L, emptyFile, redirectAttributes);

        assertThat(view).isEqualTo("redirect:/admin/submissions/42");
        assertThat(redirectAttributes.getFlashAttributes().get("reportUploadError"))
                .isEqualTo("Choose a PDF or CSV report file before uploading.");
        verifyNoInteractions(submissionService);
    }

    @Test
    void submissionStatusesReturnsCurrentWorkflowAndPaymentStatuses() {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", 42L);
        submission.setStatus(SubmissionStatus.COMPLETED);
        submission.setPaymentStatus(PaymentStatus.PAID);
        when(submissionService.findAll()).thenReturn(List.of(submission));

        List<AdminController.SubmissionStatusSnapshot> snapshots = controller.submissionStatuses();

        assertThat(snapshots).containsExactly(
                new AdminController.SubmissionStatusSnapshot(42L, "COMPLETED", "PAID")
        );
    }
}
