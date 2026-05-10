package com.recruiter.portal.service;

import com.recruiter.portal.entity.Submission;

public interface EmailService {
    void sendSubmissionReceivedToAdmin(Submission submission);
    void sendSubmissionConfirmationToClient(Submission submission);
    void sendReportsReadyToClient(Submission submission);
    void sendPaymentConfirmedToClient(Submission submission);

    default boolean isEnabled() {
        return true;
    }

    default String deliveryMode() {
        return "email";
    }
}
