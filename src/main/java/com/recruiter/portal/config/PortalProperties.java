package com.recruiter.portal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "recruiter.portal")
public class PortalProperties {
    private String publicBaseUrl = "http://localhost:8080";
    private String storageRoot = "uploads";
    private boolean jdAnalysisEnabled;
    private int maxSeparateCvFiles = 50;
    private Email email = new Email();
    private Admin admin = new Admin();

    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public String getStorageRoot() { return storageRoot; }
    public void setStorageRoot(String storageRoot) { this.storageRoot = storageRoot; }
    public boolean isJdAnalysisEnabled() { return jdAnalysisEnabled; }
    public void setJdAnalysisEnabled(boolean jdAnalysisEnabled) { this.jdAnalysisEnabled = jdAnalysisEnabled; }
    public int getMaxSeparateCvFiles() { return maxSeparateCvFiles; }
    public void setMaxSeparateCvFiles(int maxSeparateCvFiles) { this.maxSeparateCvFiles = maxSeparateCvFiles; }
    public Email getEmail() { return email; }
    public void setEmail(Email email) { this.email = email; }
    public Admin getAdmin() { return admin; }
    public void setAdmin(Admin admin) { this.admin = admin; }

    public static class Email {
        private boolean enabled;
        private String fromAddress = "no-reply@example.com";
        private String fromName = "Recruiter Screening";
        private String adminAddress;
        private String replyTo;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getFromAddress() { return fromAddress; }
        public void setFromAddress(String fromAddress) { this.fromAddress = fromAddress; }
        public String getFromName() { return fromName; }
        public void setFromName(String fromName) { this.fromName = fromName; }
        public String getAdminAddress() { return adminAddress; }
        public void setAdminAddress(String adminAddress) { this.adminAddress = adminAddress; }
        public String getReplyTo() { return replyTo; }
        public void setReplyTo(String replyTo) { this.replyTo = replyTo; }
    }

    public static class Admin {
        private String username = "admin";
        private String password = "change-me";

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }
}
