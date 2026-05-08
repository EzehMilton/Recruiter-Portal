package com.recruiter.portal.service;

import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;

public interface FileStorageService {
    UploadedFile store(Submission submission, MultipartFile file, FileCategory category) throws IOException;
    Resource loadAsResource(UploadedFile uploadedFile);
    Path resolve(UploadedFile uploadedFile);
}
