package com.recruiter.portal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "recruiter.portal")
public class PortalProperties {
    private String storageRoot = "uploads";
    private boolean jdAnalysisEnabled;
    private int maxSeparateCvFiles = 50;
    private Admin admin = new Admin();

    public String getStorageRoot() { return storageRoot; }
    public void setStorageRoot(String storageRoot) { this.storageRoot = storageRoot; }
    public boolean isJdAnalysisEnabled() { return jdAnalysisEnabled; }
    public void setJdAnalysisEnabled(boolean jdAnalysisEnabled) { this.jdAnalysisEnabled = jdAnalysisEnabled; }
    public int getMaxSeparateCvFiles() { return maxSeparateCvFiles; }
    public void setMaxSeparateCvFiles(int maxSeparateCvFiles) { this.maxSeparateCvFiles = maxSeparateCvFiles; }
    public Admin getAdmin() { return admin; }
    public void setAdmin(Admin admin) { this.admin = admin; }

    public static class Admin {
        private String username = "admin";
        private String password = "change-me";

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }
}
