package com.techstore.checkout.vnpay;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tiện ích ký và xác thực chữ ký HMAC-SHA512 theo chuẩn VNPay v2.1.0.
 */
public final class VnpayUtil {

    private VnpayUtil() {
    }

    public static String buildSignedPaymentUrl(String basePayUrl, Map<String, String> rawParams, String hashSecret) {
        TreeMap<String, String> sorted = new TreeMap<>();
        rawParams.forEach((k, v) -> {
            if (k != null && v != null && !v.isEmpty()) {
                sorted.put(k, v);
            }
        });

        StringBuilder hashData = new StringBuilder();
        StringBuilder query = new StringBuilder();

        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            String encodedKey = URLEncoder.encode(entry.getKey(), StandardCharsets.US_ASCII);
            String encodedValue = URLEncoder.encode(entry.getValue(), StandardCharsets.US_ASCII);

            if (!hashData.isEmpty()) {
                hashData.append('&');
                query.append('&');
            }
            hashData.append(entry.getKey()).append('=').append(encodedValue);
            query.append(encodedKey).append('=').append(encodedValue);
        }

        String secureHash = hmacSha512(hashSecret, hashData.toString());
        return basePayUrl + "?" + query + "&vnp_SecureHash=" + secureHash;
    }

    public static boolean verifySignature(Map<String, String> params, String hashSecret) {
        if (params == null || hashSecret == null || hashSecret.isBlank()) {
            return false;
        }
        String receivedHash = params.get("vnp_SecureHash");
        if (receivedHash == null || receivedHash.isBlank()) {
            return false;
        }

        TreeMap<String, String> sorted = new TreeMap<>();
        params.forEach((k, v) -> {
            if (k != null && k.startsWith("vnp_")
                    && !"vnp_SecureHash".equals(k)
                    && !"vnp_SecureHashType".equals(k)
                    && v != null && !v.isEmpty()) {
                sorted.put(k, v);
            }
        });

        StringBuilder hashData = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (!hashData.isEmpty()) {
                hashData.append('&');
            }
            String encodedValue = URLEncoder.encode(entry.getValue(), StandardCharsets.US_ASCII);
            hashData.append(entry.getKey()).append('=').append(encodedValue);
        }

        String expectedHash = hmacSha512(hashSecret, hashData.toString());
        return expectedHash.equalsIgnoreCase(receivedHash.trim());
    }

    public static String hmacSha512(String key, String data) {
        try {
            Mac hmac512 = Mac.getInstance("HmacSHA512");
            SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512");
            hmac512.init(secretKey);
            byte[] result = hmac512.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(result.length * 2);
            for (byte b : result) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo chữ ký HMAC-SHA512 cho VNPay", ex);
        }
    }
}
