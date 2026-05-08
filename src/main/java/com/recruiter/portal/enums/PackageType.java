package com.recruiter.portal.enums;

public enum PackageType {
    QUICK("Quick Screen", "Up to 50 CVs"),
    STANDARD("Standard Screen", "Up to 100 CVs"),
    PREMIUM("Premium Pack", "Up to 250 CVs");

    private final String displayName;
    private final String capacity;

    PackageType(String displayName, String capacity) {
        this.displayName = displayName;
        this.capacity = capacity;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getCapacity() {
        return capacity;
    }
}
