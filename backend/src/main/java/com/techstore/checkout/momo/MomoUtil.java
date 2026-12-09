package com.techstore.checkout.momo;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

public final class MomoUtil {

    private MomoUtil() {
    }

    public static String hmacSha256(String secretKey, String data) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            hmac.init(keySpec);
            byte[] bytes = hmac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo chữ ký HMAC-SHA256 cho MoMo", ex);
        }
    }

    public static String buildCreateRawSignature(
            String accessKey,
            long amount,
            String extraData,
            String ipnUrl,
            String orderId,
            String orderInfo,
            String partnerCode,
            String redirectUrl,
            String requestId,
            String requestType
    ) {
        return "accessKey=" + safe(accessKey)
                + "&amount=" + amount
                + "&extraData=" + safe(extraData)
                + "&ipnUrl=" + safe(ipnUrl)
                + "&orderId=" + safe(orderId)
                + "&orderInfo=" + safe(orderInfo)
                + "&partnerCode=" + safe(partnerCode)
                + "&redirectUrl=" + safe(redirectUrl)
                + "&requestId=" + safe(requestId)
                + "&requestType=" + safe(requestType);
    }

    public static String buildRedirectRawSignature(String accessKey, Map<String, String> params) {
        return "accessKey=" + safe(accessKey)
                + "&amount=" + safe(params.get("amount"))
                + "&extraData=" + safe(params.get("extraData"))
                + "&message=" + safe(params.get("message"))
                + "&orderId=" + safe(params.get("orderId"))
                + "&orderInfo=" + safe(params.get("orderInfo"))
                + "&orderType=" + safe(params.get("orderType"))
                + "&partnerCode=" + safe(params.get("partnerCode"))
                + "&payType=" + safe(params.get("payType"))
                + "&requestId=" + safe(params.get("requestId"))
                + "&responseTime=" + safe(params.get("responseTime"))
                + "&resultCode=" + safe(params.get("resultCode"))
                + "&transId=" + safe(params.get("transId"));
    }

    public static boolean verifyRedirectSignature(Map<String, String> params, String accessKey, String secretKey) {
        if (params == null || secretKey == null || secretKey.isBlank()) {
            return false;
        }
        String receivedSignature = params.get("signature");
        if (receivedSignature == null || receivedSignature.isBlank()) {
            return false;
        }
        String raw = buildRedirectRawSignature(accessKey, params);
        String expected = hmacSha256(secretKey, raw);
        return MessageDigest.isEqual(
                expected.toLowerCase().getBytes(StandardCharsets.UTF_8),
                receivedSignature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String safe(String value) {
        return value != null ? value : "";
    }
}
