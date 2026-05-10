package com.recruiter.portal.service;

import com.recruiter.portal.entity.Submission;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class TransactionalEmailEventListener {
    private final SubmissionService submissionService;
    private final EmailService emailService;

    public TransactionalEmailEventListener(SubmissionService submissionService, EmailService emailService) {
        this.submissionService = submissionService;
        this.emailService = emailService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSubmissionCreated(SubmissionCreatedEvent event) {
        Submission submission = submissionService.require(event.submissionId());
        emailService.sendSubmissionReceivedToAdmin(submission);
        emailService.sendSubmissionConfirmationToClient(submission);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReportsReady(ReportsReadyEvent event) {
        emailService.sendReportsReadyToClient(submissionService.require(event.submissionId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentConfirmed(PaymentConfirmedEvent event) {
        emailService.sendPaymentConfirmedToClient(submissionService.require(event.submissionId()));
    }
}
