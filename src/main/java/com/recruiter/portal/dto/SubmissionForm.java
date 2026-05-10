package com.recruiter.portal.dto;

import com.recruiter.portal.enums.PackageType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

public class SubmissionForm {
    @NotNull
    private PackageType packageType = PackageType.STANDARD;
    @NotBlank
    private String companyName;
    @NotBlank
    private String contactName;
    @NotBlank
    @Email
    private String contactEmail;
    @NotBlank
    private String vacancyTitle;
    @NotBlank
    private String industry;
    private String jobDescriptionText;
    private MultipartFile jobDescriptionFile;
    @NotNull
    private Integer shortlistSize = 5;
    private List<MultipartFile> cvFiles = new ArrayList<>();
    private String additionalNotes;
    @AssertTrue(message = "You must confirm permission to upload and process candidate CVs for this vacancy.")
    private boolean consentAccepted;

    @AssertTrue(message = "Enter a job description or upload a job description file.")
    public boolean isJobDescriptionProvided() {
        boolean textPresent = jobDescriptionText != null && !jobDescriptionText.isBlank();
        boolean filePresent = jobDescriptionFile != null && !jobDescriptionFile.isEmpty();
        return textPresent || filePresent;
    }

    public PackageType getPackageType() { return packageType; }
    public void setPackageType(PackageType packageType) { this.packageType = packageType; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getContactName() { return contactName; }
    public void setContactName(String contactName) { this.contactName = contactName; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public String getVacancyTitle() { return vacancyTitle; }
    public void setVacancyTitle(String vacancyTitle) { this.vacancyTitle = vacancyTitle; }
    public String getIndustry() { return industry; }
    public void setIndustry(String industry) { this.industry = industry; }
    public String getJobDescriptionText() { return jobDescriptionText; }
    public void setJobDescriptionText(String jobDescriptionText) { this.jobDescriptionText = jobDescriptionText; }
    public MultipartFile getJobDescriptionFile() { return jobDescriptionFile; }
    public void setJobDescriptionFile(MultipartFile jobDescriptionFile) { this.jobDescriptionFile = jobDescriptionFile; }
    public Integer getShortlistSize() { return shortlistSize; }
    public void setShortlistSize(Integer shortlistSize) { this.shortlistSize = shortlistSize; }
    public List<MultipartFile> getCvFiles() { return cvFiles; }
    public void setCvFiles(List<MultipartFile> cvFiles) { this.cvFiles = cvFiles; }
    public String getAdditionalNotes() { return additionalNotes; }
    public void setAdditionalNotes(String additionalNotes) { this.additionalNotes = additionalNotes; }
    public boolean isConsentAccepted() { return consentAccepted; }
    public void setConsentAccepted(boolean consentAccepted) { this.consentAccepted = consentAccepted; }
}
