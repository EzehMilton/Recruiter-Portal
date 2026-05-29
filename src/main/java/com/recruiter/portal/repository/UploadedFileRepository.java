package com.recruiter.portal.repository;

import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UploadedFileRepository extends JpaRepository<UploadedFile, Long> {
    List<UploadedFile> findBySubmissionIdOrderByCreatedAtAsc(Long submissionId);
    List<UploadedFile> findBySubmissionIdAndFileCategoryOrderByCreatedAtAsc(Long submissionId, FileCategory fileCategory);
    boolean existsBySubmissionIdAndFileCategory(Long submissionId, FileCategory fileCategory);
    long countBySubmissionIdAndFileCategory(Long submissionId, FileCategory fileCategory);
    Optional<UploadedFile> findByIdAndSubmissionIdAndFileCategory(Long id, Long submissionId, FileCategory fileCategory);
}
