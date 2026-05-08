package com.recruiter.portal.service;

import com.recruiter.portal.entity.Submission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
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
        log.info("EMAIL client {}: Reports ready for {}. Access URL: /reports/{}",
                submission.getContactEmail(), submission.getReference(), submission.getAccessToken());
    }
}
