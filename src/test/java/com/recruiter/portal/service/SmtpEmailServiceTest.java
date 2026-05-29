package com.recruiter.portal.service;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.config.StripeProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.FileCategory;
import com.recruiter.portal.enums.PackageType;
import com.recruiter.portal.repository.UploadedFileRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailServiceTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final PortalProperties properties = properties();
    private final StripeProperties stripeProperties = new StripeProperties();
    private final UploadedFileRepository uploadedFileRepository = mock(UploadedFileRepository.class);
    private final SmtpEmailService service = new SmtpEmailService(mailSender, properties, stripeProperties, uploadedFileRepository);

    @Test
    void adminNotificationUsesConfiguredAdminEmail() throws Exception {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage());

        service.sendSubmissionReceivedToAdmin(submission());

        MimeMessage sent = sentMessage();
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("admin@example.com");
        assertThat(sent.getSubject()).isEqualTo("New screening submission - SUB-123");
        assertThat(sent.getContent().toString()).contains("Admin link:");
        assertThat(sent.getContent().toString()).contains("https://portal.example.com/admin/submissions/42");
    }

    @Test
    void clientConfirmationUsesSubmissionContactEmail() throws Exception {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage());

        service.sendSubmissionConfirmationToClient(submission());

        MimeMessage sent = sentMessage();
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("client@example.com");
        assertThat(sent.getSubject()).isEqualTo("We received your screening request - SUB-123");
        assertThat(sent.getContent().toString()).contains("Your screening request has been received.");
    }

    @Test
    void reportsReadyEmailContainsReportAccessUrl() throws Exception {
        MimeMessage sent = reportsReadyMessage(2L);
        String content = sent.getContent().toString();
        assertThat(sent.getSubject()).isEqualTo("Screening Complete - SUB-123");
        assertThat(content).contains("Screening Complete");
        assertThat(content).contains("Vacancy: Java Developer");
        assertThat(content).contains("Reference: SUB-123");
        assertThat(content).contains("Package: Standard Screen");
        assertThat(content).contains("""
                Reports prepared:

                Screening Summary Report
                Candidate Assessment Reports (1 candidate shortlisted)
                Interview Support Materials""");
        assertThat(content).doesNotContain("Reports Available:");
        assertThat(content).contains("Completed: 29 May 2026");
        assertThat(content).contains("Status: Ready for download");
        assertThat(content).contains("Payment Required: £99 GBP");
        assertThat(content).contains("After payment, you'll be able to download the screening reports prepared for this vacancy.");
        assertThat(content).contains("https://portal.example.com/reports/access-token");
        assertThat(content).contains("Open the secure link below to complete payment");
    }

    @Test
    void reportsReadyEmailSaysNoCandidateShortlistedWhenOnlySummaryReportExists() throws Exception {
        String content = reportsReadyMessage(1L).getContent().toString();

        assertThat(content).contains("""
                Reports prepared:

                Screening Summary Report (No candidate shortlisted)""");
        assertThat(content).doesNotContain("Candidate Assessment Reports");
        assertThat(content).doesNotContain("Interview Support Materials");
    }

    @Test
    void reportsReadyEmailPluralizesShortlistedCandidates() throws Exception {
        String content = reportsReadyMessage(10L).getContent().toString();

        assertThat(content).contains("""
                Reports prepared:

                Screening Summary Report
                Candidate Assessment Reports (9 candidates shortlisted)
                Interview Support Materials""");
    }

    @Test
    void paymentConfirmedEmailIsShortAndActionable() throws Exception {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage());

        service.sendPaymentConfirmedToClient(submission());

        MimeMessage sent = sentMessage();
        assertThat(sent.getSubject()).isEqualTo("Payment confirmed - your screening reports are available");
        assertThat(sent.getContent().toString()).contains("You can now download your screening reports");
    }

    @Test
    void missingAdminEmailDoesNotSendOrThrow() {
        properties.getEmail().setAdminAddress("");

        service.sendSubmissionReceivedToAdmin(submission());

        verify(mailSender, never()).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
    }

    @Test
    void disabledEmailDoesNotSendOrThrow() {
        properties.getEmail().setEnabled(false);

        service.sendSubmissionConfirmationToClient(submission());

        verify(mailSender, never()).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
    }

    private MimeMessage sentMessage() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        return captor.getValue();
    }

    private MimeMessage mimeMessage() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    private MimeMessage reportsReadyMessage(long reportCount) {
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage());
        when(uploadedFileRepository.countBySubmissionIdAndFileCategory(42L, FileCategory.GENERATED_REPORT)).thenReturn(reportCount);

        service.sendReportsReadyToClient(submission());

        return sentMessage();
    }

    private PortalProperties properties() {
        PortalProperties properties = new PortalProperties();
        properties.setPublicBaseUrl("https://portal.example.com");
        properties.getEmail().setEnabled(true);
        properties.getEmail().setFromAddress("no-reply@example.com");
        properties.getEmail().setFromName("Recruiter Screening");
        properties.getEmail().setAdminAddress("admin@example.com");
        properties.getEmail().setReplyTo("support@example.com");
        return properties;
    }

    private Submission submission() {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", 42L);
        ReflectionTestUtils.setField(submission, "createdAt", Instant.parse("2026-05-10T08:30:00Z"));
        ReflectionTestUtils.setField(submission, "updatedAt", Instant.parse("2026-05-29T08:30:00Z"));
        submission.setReference("SUB-123");
        submission.setCompanyName("Acme");
        submission.setContactName("Sarah");
        submission.setContactEmail("client@example.com");
        submission.setVacancyTitle("Java Developer");
        submission.setPackageType(PackageType.STANDARD);
        submission.setShortlistSize(5);
        submission.setIndustry("Technology");
        submission.setAccessToken("access-token");
        return submission;
    }
}
