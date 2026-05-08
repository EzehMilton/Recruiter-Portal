package com.recruiter.portal.service;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LocalFileStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void storesIncomingFilesUnderSubmissionReference() throws Exception {
        PortalProperties properties = new PortalProperties();
        properties.setStorageRoot(tempDir.toString());
        LocalFileStorageService service = new LocalFileStorageService(properties);
        Submission submission = new Submission();
        submission.setReference("SUB-TEST-123");

        UploadedFile stored = service.store(submission,
                new MockMultipartFile("cvFiles", "candidate.pdf", "application/pdf", "content".getBytes()),
                FileCategory.CV);

        assertThat(stored.getStoragePath()).contains("SUB-TEST-123").contains("incoming");
        assertThat(Files.readString(service.resolve(stored))).isEqualTo("content");
    }
}
