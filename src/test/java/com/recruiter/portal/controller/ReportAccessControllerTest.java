package com.recruiter.portal.controller;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PackageType;
import com.recruiter.portal.enums.PaymentStatus;
import com.recruiter.portal.repository.UploadedFileRepository;
import com.recruiter.portal.service.FileStorageService;
import com.recruiter.portal.service.StripeCheckoutService;
import com.recruiter.portal.service.SubmissionService;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ReportAccessControllerTest {

    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final UploadedFileRepository uploadedFileRepository = mock(UploadedFileRepository.class);
    private final FileStorageService fileStorageService = mock(FileStorageService.class);
    private final StripeCheckoutService stripeCheckoutService = mock(StripeCheckoutService.class);
    private final ReportAccessController controller = new ReportAccessController(
            submissionService,
            uploadedFileRepository,
            fileStorageService,
            stripeCheckoutService
    );

    @Test
    void successQueryParameterDoesNotMarkSubmissionPaid() {
        Submission submission = submission(PaymentStatus.PAYMENT_PENDING);
        ExtendedModelMap model = new ExtendedModelMap();
        when(submissionService.requireByToken("token")).thenReturn(submission);
        when(submissionService.files(42L, FileCategory.GENERATED_REPORT)).thenReturn(List.of());
        when(submissionService.hasGeneratedReports(42L)).thenReturn(true);
        when(stripeCheckoutService.amountFor(submission)).thenReturn(9900L);
        when(stripeCheckoutService.currency()).thenReturn("GBP");

        String view = controller.reportAccess("token", "success", model);

        assertThat(view).isEqualTo("reports-access");
        assertThat(submission.getPaymentStatus()).isEqualTo(PaymentStatus.PAYMENT_PENDING);
        assertThat(model.get("paymentSuccess")).isEqualTo(true);
        verifyNoMoreInteractions(uploadedFileRepository, fileStorageService);
    }

    @Test
    void clientCannotDownloadReportBeforePaymentIsPaid() {
        when(submissionService.requireByToken("token")).thenReturn(submission(PaymentStatus.PAYMENT_PENDING));

        assertThatThrownBy(() -> controller.downloadReport("token", 99L))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403 FORBIDDEN");
    }

    @Test
    void clientCanDownloadGeneratedReportAfterPaymentIsPaid() {
        Submission submission = submission(PaymentStatus.PAID);
        UploadedFile report = new UploadedFile();
        report.setOriginalFilename("report.pdf");
        when(submissionService.requireByToken("token")).thenReturn(submission);
        when(uploadedFileRepository.findByIdAndSubmissionIdAndFileCategory(99L, 42L, FileCategory.GENERATED_REPORT))
                .thenReturn(Optional.of(report));
        when(fileStorageService.loadAsResource(report)).thenReturn(new ByteArrayResource("pdf".getBytes()));

        ResponseEntity<?> response = controller.downloadReport("token", 99L);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
    }

    private Submission submission(PaymentStatus paymentStatus) {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", 42L);
        submission.setPaymentStatus(paymentStatus);
        submission.setPackageType(PackageType.STANDARD);
        return submission;
    }
}
