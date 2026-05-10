package com.recruiter.portal.controller;

import com.recruiter.portal.repository.UploadedFileRepository;
import com.recruiter.portal.service.EmailService;
import com.recruiter.portal.service.FileStorageService;
import com.recruiter.portal.service.SubmissionService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdminControllerTest {

    private final SubmissionService submissionService = mock(SubmissionService.class);
    private final AdminController controller = new AdminController(
            submissionService,
            mock(UploadedFileRepository.class),
            mock(FileStorageService.class),
            mock(EmailService.class)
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
}
