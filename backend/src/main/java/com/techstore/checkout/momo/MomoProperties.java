package com.techstore.checkout.momo;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.momo")
public record MomoProperties(
        String partnerCode,
        String accessKey,
        String secretKey,
        String endpoint,
        String redirectUrl,
        String ipnUrl
) {
    public boolean isConfigured() {
        return partnerCode != null && !partnerCode.isBlank()
                && accessKey != null && !accessKey.isBlank()
                && secretKey != null && !secretKey.isBlank();
    }

    public String endpointOrDefault() {
        return (endpoint != null && !endpoint.isBlank())
                ? endpoint.trim()
                : "https://test-payment.momo.vn/v2/gateway/api/create";
    }

    public String redirectUrlOrDefault() {
        return (redirectUrl != null && !redirectUrl.isBlank())
                ? redirectUrl.trim()
                : "http://localhost:5173/checkout/momo-return";
    }

    public String ipnUrlOrDefault() {
        return (ipnUrl != null && !ipnUrl.isBlank())
                ? ipnUrl.trim()
                : "https://webhook.site/tech-store-momo-ipn";
    }
}
