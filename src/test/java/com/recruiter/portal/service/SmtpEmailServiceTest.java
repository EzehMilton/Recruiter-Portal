package com.recruiter.portal.service;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.enums.PackageType;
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
    private final SmtpEmailService service = new SmtpEmailService(mailSender, properties);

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
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage());

        service.sendReportsReadyToClient(submission());

        MimeMessage sent = sentMessage();
        assertThat(sent.getSubject()).isEqualTo("Your screening reports are ready - SUB-123");
        assertThat(sent.getContent().toString()).contains("https://portal.example.com/reports/access-token");
        assertThat(sent.getContent().toString()).contains("Open the secure link below to complete payment");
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
