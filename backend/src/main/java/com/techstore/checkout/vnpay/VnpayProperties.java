package com.techstore.checkout.vnpay;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.vnpay")
public record VnpayProperties(
        String tmnCode,
        String hashSecret,
        String payUrl,
        String returnUrl
) {
    public boolean isConfigured() {
        return tmnCode != null && !tmnCode.isBlank()
                && hashSecret != null && !hashSecret.isBlank();
    }

    public String payUrlOrDefault() {
        return (payUrl != null && !payUrl.isBlank())
                ? payUrl.trim()
                : "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html";
    }

    public String returnUrlOrDefault() {
        return (returnUrl != null && !returnUrl.isBlank())
                ? returnUrl.trim()
                : "http://localhost:5173/checkout/vnpay-return";
    }
}
