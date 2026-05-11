package com.recruiter.portal.service;

import com.recruiter.portal.entity.Submission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!prod & !smtp & !mailtrap")
public class LoggingEmailService implements EmailService {
    private static final Logger log = LoggerFactory.getLogger(LoggingEmailService.class);

    @Override
    public void sendSubmissionReceivedToAdmin(Submission submission) {
        log.info("EMAIL admin: New portal submission {} from {} for {}",
                submission.getReference(), submission.getCompanyName(), submission.getVacancyTitle());
    }

    @Override
    public void sendSubmissionConfirmationToClient(Submission submission) {
        log.info("EMAIL client {}: Submission {} received.",
                submission.getContactEmail(), submission.getReference());
    }

    @Override
    public void sendReportsReadyToClient(Submission submission) {
        log.info("EMAIL client {}: Reports ready for {}. Report access token={}",
                submission.getContactEmail(), submission.getReference(), maskToken(submission.getAccessToken()));
    }

    @Override
    public void sendPaymentConfirmedToClient(Submission submission) {
        log.info("EMAIL client {}: Payment confirmed for {}. Report access token={}",
                submission.getContactEmail(), submission.getReference(), maskToken(submission.getAccessToken()));
    }

    @Override
    public String deliveryMode() {
        return "Logging";
    }

    private String maskToken(String token) {
        if (token == null || token.length() <= 8) {
            return "****";
        }
        return token.substring(0, 4) + "..." + token.substring(token.length() - 4);
    }
}
