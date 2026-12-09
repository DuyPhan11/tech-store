package com.techstore.checkout.momo;

import com.fasterxml.jackson.databind.JsonNode;
import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;
import com.techstore.checkout.service.CheckoutService;
import com.techstore.common.storage.ImageStorageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@EnableConfigurationProperties(MomoProperties.class)
public class MomoServiceImpl implements MomoService {

    private static final Logger log = LoggerFactory.getLogger(MomoServiceImpl.class);
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final MomoProperties properties;
    private final CheckoutService checkoutService;
    private final MomoGatewayClient gatewayClient;

    private final Map<String, PendingMomoCheckout> pendingByOrderId = new ConcurrentHashMap<>();
    private final Map<String, ConfirmedMomoOrder> confirmedByOrderId = new ConcurrentHashMap<>();

    public MomoServiceImpl(
            MomoProperties properties,
            CheckoutService checkoutService,
            MomoGatewayClient gatewayClient
    ) {
        this.properties = properties;
        this.checkoutService = checkoutService;
        this.gatewayClient = gatewayClient;
    }

    @Override
    public MomoCreateResponse createPayment(Long userId, CheckoutRequest request) {
        if (!properties.isConfigured()) {
            throw new ImageStorageException("Cổng thanh toán MoMo Sandbox chưa được cấu hình (MOMO_PARTNER_CODE / MOMO_ACCESS_KEY / MOMO_SECRET_KEY)");
        }

        BigDecimal finalAmount = checkoutService.validateAndQuoteForVnpay(userId, request);
        long amountVnd = finalAmount.longValue();
        if (amountVnd < 1000L || amountVnd > 50_000_000L) {
            throw new IllegalArgumentException("Số tiền thanh toán qua MoMo Sandbox phải từ 1.000đ đến 50.000.000đ");
        }

        LocalDateTime nowVn = LocalDateTime.now(VN_ZONE);
        String momoOrderId = "MOMO" + nowVn.format(TIME_FMT)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String requestId = momoOrderId;
        String orderInfo = "Thanh toan don hang Tech Store " + momoOrderId;
        String extraData = "";
        String requestType = "captureWallet";
        String partnerCode = properties.partnerCode().trim();
        String accessKey = properties.accessKey().trim();
        String secretKey = properties.secretKey().trim();
        String redirectUrl = properties.redirectUrlOrDefault();
        String ipnUrl = properties.ipnUrlOrDefault();

        String rawSignature = MomoUtil.buildCreateRawSignature(
                accessKey,
                amountVnd,
                extraData,
                ipnUrl,
                momoOrderId,
                orderInfo,
                partnerCode,
                redirectUrl,
                requestId,
                requestType
        );
        String signature = MomoUtil.hmacSha256(secretKey, rawSignature);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerCode", partnerCode);
        payload.put("partnerName", "Tech Store");
        payload.put("storeId", "TechStoreMain");
        payload.put("requestId", requestId);
        payload.put("amount", amountVnd);
        payload.put("orderId", momoOrderId);
        payload.put("orderInfo", orderInfo);
        payload.put("redirectUrl", redirectUrl);
        payload.put("ipnUrl", ipnUrl);
        payload.put("lang", "vi");
        payload.put("extraData", extraData);
        payload.put("requestType", requestType);
        payload.put("signature", signature);

        JsonNode momoRes = gatewayClient.createTransaction(properties.endpointOrDefault(), payload);
        int resultCode = momoRes.path("resultCode").asInt(-1);
        String payUrl = momoRes.path("payUrl").asText("");
        if (resultCode != 0 || payUrl.isBlank()) {
            String message = momoRes.path("message").asText("Không thể khởi tạo phiên thanh toán MoMo Sandbox");
            throw new ImageStorageException("MoMo Sandbox từ chối khởi tạo giao dịch (resultCode=" + resultCode + "): " + message);
        }

        pendingByOrderId.put(momoOrderId, new PendingMomoCheckout(userId, request, amountVnd, nowVn.plusMinutes(20)));
        log.info("Đã tạo phiên thanh toán MoMo: userId={}, momoOrderId={}, amountVnd={}", userId, momoOrderId, amountVnd);
        return new MomoCreateResponse(payUrl, momoOrderId, requestId, amountVnd);
    }

    @Override
    public CheckoutResponse confirmPayment(Long userId, Map<String, String> momoParams) {
        if (!properties.isConfigured()) {
            throw new ImageStorageException("Cổng thanh toán MoMo Sandbox chưa được cấu hình (MOMO_PARTNER_CODE / MOMO_ACCESS_KEY / MOMO_SECRET_KEY)");
        }

        if (!MomoUtil.verifyRedirectSignature(
                momoParams,
                properties.accessKey().trim(),
                properties.secretKey().trim()
        )) {
            throw new IllegalArgumentException("Chữ ký xác thực MoMo không hợp lệ");
        }

        String momoOrderId = momoParams.get("orderId");
        if (momoOrderId == null || momoOrderId.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã giao dịch MoMo (orderId)");
        }

        ConfirmedMomoOrder confirmed = confirmedByOrderId.get(momoOrderId);
        if (confirmed != null) {
            if (!confirmed.userId().equals(userId)) {
                throw new IllegalArgumentException("Giao dịch MoMo không thuộc tài khoản đang đăng nhập");
            }
            return confirmed.response();
        }

        PendingMomoCheckout pending = pendingByOrderId.get(momoOrderId);
        if (pending == null) {
            throw new IllegalArgumentException("Phiên thanh toán MoMo không tồn tại hoặc đã hết hạn");
        }
        if (!pending.userId().equals(userId)) {
            throw new IllegalArgumentException("Giao dịch MoMo không thuộc tài khoản đang đăng nhập");
        }
        if (LocalDateTime.now(VN_ZONE).isAfter(pending.expiresAt())) {
            pendingByOrderId.remove(momoOrderId);
            throw new IllegalArgumentException("Phiên thanh toán MoMo đã hết hạn. Vui lòng đặt lại đơn hàng.");
        }

        String resultCode = momoParams.get("resultCode");
        if (!"0".equals(resultCode)) {
            pendingByOrderId.remove(momoOrderId);
            String message = momoParams.getOrDefault("message", "Giao dịch bị hủy hoặc thất bại");
            throw new IllegalArgumentException(
                    "Thanh toán MoMo không thành công hoặc đã bị hủy (Mã lỗi: "
                            + (resultCode != null ? resultCode : "UNKNOWN")
                            + " - " + message + "). Đơn hàng chưa được tạo."
            );
        }

        String rawAmount = momoParams.get("amount");
        if (rawAmount == null || !String.valueOf(pending.amountVnd()).equals(rawAmount.trim())) {
            throw new IllegalArgumentException("Số tiền xác thực từ MoMo không khớp với đơn hàng");
        }

        synchronized (pending) {
            ConfirmedMomoOrder doubleCheck = confirmedByOrderId.get(momoOrderId);
            if (doubleCheck != null) {
                return doubleCheck.response();
            }
            CheckoutResponse response = checkoutService.completeMomoCheckout(
                    userId,
                    pending.request(),
                    momoParams.get("transId")
            );
            confirmedByOrderId.put(momoOrderId, new ConfirmedMomoOrder(userId, response));
            pendingByOrderId.remove(momoOrderId);
            return response;
        }
    }

    private record PendingMomoCheckout(Long userId, CheckoutRequest request, long amountVnd, LocalDateTime expiresAt) {
    }

    private record ConfirmedMomoOrder(Long userId, CheckoutResponse response) {
    }
}
