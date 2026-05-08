package com.recruiter.portal.enums;

public enum PackageType {
    QUICK("Quick Screen", "Up to 50 CVs", "From £49", "Fast first-pass screening for smaller candidate batches."),
    STANDARD("Standard Screen", "Up to 100 CVs", "From £99", "AI-assisted screening for typical hiring rounds."),
    PREMIUM("Premium Campaign", "Up to 250 CVs", "From £249", "AI-assisted screening with same-day handling where available."),
    CUSTOM("Custom Screening", "Agreed manually", "Custom / From £399", "Excellent-first screening for larger or urgent campaigns.");

    private final String displayName;
    private final String capacity;
    private final String price;
    private final String description;

    PackageType(String displayName, String capacity, String price, String description) {
        this.displayName = displayName;
        this.capacity = capacity;
        this.price = price;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getCapacity() {
        return capacity;
    }

    public String getPrice() {
        return price;
    }

    public String getDescription() {
        return description;
    }

    public boolean isRecommended() {
        return this == STANDARD;
    }
}
