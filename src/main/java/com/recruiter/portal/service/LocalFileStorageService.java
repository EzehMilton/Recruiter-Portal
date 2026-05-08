package com.recruiter.portal.service;

import com.recruiter.portal.config.PortalProperties;
import com.recruiter.portal.entity.Submission;
import com.recruiter.portal.entity.UploadedFile;
import com.recruiter.portal.enums.FileCategory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.UUID;

@Service
public class LocalFileStorageService implements FileStorageService {
    private final Path root;

    public LocalFileStorageService(PortalProperties properties) {
        this.root = Paths.get(properties.getStorageRoot()).toAbsolutePath().normalize();
    }

    @Override
    public UploadedFile store(Submission submission, MultipartFile file, FileCategory category) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Cannot store an empty file.");
        }
        String original = StringUtils.cleanPath(file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename());
        String extension = extension(original);
        String stored = UUID.randomUUID() + (extension.isBlank() ? "" : "." + extension);
        Path folder = root.resolve(submission.getReference())
                .resolve(category == FileCategory.GENERATED_REPORT ? "reports" : "incoming")
                .normalize();
        Files.createDirectories(folder);
        Path target = folder.resolve(stored).normalize();
        if (!target.startsWith(root)) {
            throw new IOException("Invalid storage path.");
        }
        Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);

        UploadedFile uploadedFile = new UploadedFile();
        uploadedFile.setSubmission(submission);
        uploadedFile.setOriginalFilename(original);
        uploadedFile.setStoredFilename(stored);
        uploadedFile.setContentType(file.getContentType());
        uploadedFile.setFileSize(file.getSize());
        uploadedFile.setFileCategory(category);
        uploadedFile.setStoragePath(root.relativize(target).toString());
        return uploadedFile;
    }

    @Override
    public Resource loadAsResource(UploadedFile uploadedFile) {
        try {
            Resource resource = new UrlResource(resolve(uploadedFile).toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new IllegalArgumentException("File is not readable.");
        } catch (MalformedURLException ex) {
            throw new IllegalArgumentException("File is not readable.", ex);
        }
    }

    @Override
    public Path resolve(UploadedFile uploadedFile) {
        return root.resolve(uploadedFile.getStoragePath()).normalize();
    }

    private String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
