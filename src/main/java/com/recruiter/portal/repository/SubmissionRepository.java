package com.recruiter.portal.repository;

import com.recruiter.portal.entity.Submission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {
    Optional<Submission> findByReference(String reference);
    Optional<Submission> findByAccessToken(String accessToken);
    boolean existsByReference(String reference);
}
