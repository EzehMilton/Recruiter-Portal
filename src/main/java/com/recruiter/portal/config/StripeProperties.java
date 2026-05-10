package com.recruiter.portal.config;

import com.recruiter.portal.enums.PackageType;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "stripe")
public class StripeProperties {
    private String secretKey;
    private String webhookSecret;
    private String currency = "gbp";
    private Prices prices = new Prices();

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getWebhookSecret() {
        return webhookSecret;
    }

    public void setWebhookSecret(String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public Prices getPrices() {
        return prices;
    }

    public void setPrices(Prices prices) {
        this.prices = prices;
    }

    public long amountFor(PackageType packageType) {
        return switch (packageType) {
            case QUICK -> prices.getQuickAmountPence();
            case STANDARD -> prices.getStandardAmountPence();
            case PREMIUM -> prices.getPremiumAmountPence();
            case CUSTOM -> prices.getCustomAmountPence();
        };
    }

    public static class Prices {
        private long quickAmountPence = 4900;
        private long standardAmountPence = 9900;
        private long premiumAmountPence = 24900;
        private long customAmountPence = 39900;

        public long getQuickAmountPence() {
            return quickAmountPence;
        }

        public void setQuickAmountPence(long quickAmountPence) {
            this.quickAmountPence = quickAmountPence;
        }

        public long getStandardAmountPence() {
            return standardAmountPence;
        }

        public void setStandardAmountPence(long standardAmountPence) {
            this.standardAmountPence = standardAmountPence;
        }

        public long getPremiumAmountPence() {
            return premiumAmountPence;
        }

        public void setPremiumAmountPence(long premiumAmountPence) {
            this.premiumAmountPence = premiumAmountPence;
        }

        public long getCustomAmountPence() {
            return customAmountPence;
        }

        public void setCustomAmountPence(long customAmountPence) {
            this.customAmountPence = customAmountPence;
        }
    }
}
