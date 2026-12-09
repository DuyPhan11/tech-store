package com.techstore.checkout.vnpay;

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
@EnableConfigurationProperties(VnpayProperties.class)
public class VnpayServiceImpl implements VnpayService {

    private static final Logger log = LoggerFactory.getLogger(VnpayServiceImpl.class);
    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VNP_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final VnpayProperties properties;
    private final CheckoutService checkoutService;

    private final Map<String, PendingVnpayCheckout> pendingByTxnRef = new ConcurrentHashMap<>();
    private final Map<String, ConfirmedVnpayOrder> confirmedByTxnRef = new ConcurrentHashMap<>();

    public VnpayServiceImpl(VnpayProperties properties, CheckoutService checkoutService) {
        this.properties = properties;
        this.checkoutService = checkoutService;
    }

    @Override
    public VnpayCreateResponse createPaymentUrl(Long userId, CheckoutRequest request, String clientIp) {
        if (!properties.isConfigured()) {
            throw new ImageStorageException("Cổng thanh toán VNPay Sandbox chưa được cấu hình (VNPAY_TMN_CODE / VNPAY_HASH_SECRET)");
        }

        BigDecimal finalAmount = checkoutService.validateAndQuoteForVnpay(userId, request);
        long amountVnd = finalAmount.longValue();
        if (amountVnd <= 0) {
            throw new IllegalArgumentException("Số tiền thanh toán VNPay phải lớn hơn 0đ");
        }

        LocalDateTime nowVn = LocalDateTime.now(VN_ZONE);
        String txnRef = "VNP" + nowVn.format(VNP_TIME_FMT)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();

        pendingByTxnRef.put(txnRef, new PendingVnpayCheckout(userId, request, amountVnd, nowVn.plusMinutes(20)));

        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", properties.tmnCode().trim());
        params.put("vnp_Amount", String.valueOf(amountVnd * 100L));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", txnRef);
        params.put("vnp_OrderInfo", "Thanh toan don hang Tech Store " + txnRef);
        params.put("vnp_OrderType", "other");
        params.put("vnp_Locale", "vn");
        params.put("vnp_ReturnUrl", properties.returnUrlOrDefault());
        params.put("vnp_IpAddr", (clientIp != null && !clientIp.isBlank()) ? clientIp : "127.0.0.1");
        params.put("vnp_CreateDate", nowVn.format(VNP_TIME_FMT));
        params.put("vnp_ExpireDate", nowVn.plusMinutes(15).format(VNP_TIME_FMT));

        String paymentUrl = VnpayUtil.buildSignedPaymentUrl(
                properties.payUrlOrDefault(),
                params,
                properties.hashSecret().trim()
        );
        log.info("Đã tạo phiên thanh toán VNPay: userId={}, txnRef={}, amountVnd={}", userId, txnRef, amountVnd);
        return new VnpayCreateResponse(paymentUrl, txnRef, amountVnd);
    }

    @Override
    public CheckoutResponse confirmPayment(Long userId, Map<String, String> vnpParams) {
        if (!properties.isConfigured()) {
            throw new ImageStorageException("Cổng thanh toán VNPay Sandbox chưa được cấu hình (VNPAY_TMN_CODE / VNPAY_HASH_SECRET)");
        }

        if (!VnpayUtil.verifySignature(vnpParams, properties.hashSecret().trim())) {
            throw new IllegalArgumentException("Chữ ký xác thực VNPay không hợp lệ");
        }

        String txnRef = vnpParams.get("vnp_TxnRef");
        if (txnRef == null || txnRef.isBlank()) {
            throw new IllegalArgumentException("Thiếu mã giao dịch VNPay (vnp_TxnRef)");
        }

        // Idempotent: nếu đã xác nhận trước đó (ví dụ F5 lại trang return) thì trả lại đơn đã tạo
        ConfirmedVnpayOrder confirmed = confirmedByTxnRef.get(txnRef);
        if (confirmed != null) {
            if (!confirmed.userId().equals(userId)) {
                throw new IllegalArgumentException("Giao dịch VNPay không thuộc tài khoản đang đăng nhập");
            }
            return confirmed.response();
        }

        PendingVnpayCheckout pending = pendingByTxnRef.get(txnRef);
        if (pending == null) {
            throw new IllegalArgumentException("Phiên thanh toán VNPay không tồn tại hoặc đã hết hạn");
        }
        if (!pending.userId().equals(userId)) {
            throw new IllegalArgumentException("Giao dịch VNPay không thuộc tài khoản đang đăng nhập");
        }
        if (LocalDateTime.now(VN_ZONE).isAfter(pending.expiresAt())) {
            pendingByTxnRef.remove(txnRef);
            throw new IllegalArgumentException("Phiên thanh toán VNPay đã hết hạn. Vui lòng đặt lại đơn hàng.");
        }

        String responseCode = vnpParams.get("vnp_ResponseCode");
        String txStatus = vnpParams.get("vnp_TransactionStatus");
        if (!"00".equals(responseCode) || (txStatus != null && !"00".equals(txStatus))) {
            pendingByTxnRef.remove(txnRef);
            throw new IllegalArgumentException(
                    "Thanh toán VNPay không thành công hoặc đã bị hủy (Mã lỗi: "
                            + (responseCode != null ? responseCode : "UNKNOWN")
                            + "). Đơn hàng chưa được tạo."
            );
        }

        String rawAmount = vnpParams.get("vnp_Amount");
        long expectedVnpAmount = pending.amountVnd() * 100L;
        if (rawAmount == null || !String.valueOf(expectedVnpAmount).equals(rawAmount.trim())) {
            throw new IllegalArgumentException("Số tiền xác thực từ VNPay không khớp với đơn hàng");
        }

        synchronized (pending) {
            ConfirmedVnpayOrder doubleCheck = confirmedByTxnRef.get(txnRef);
            if (doubleCheck != null) {
                return doubleCheck.response();
            }
            CheckoutResponse response = checkoutService.completeVnpayCheckout(
                    userId,
                    pending.request(),
                    vnpParams.get("vnp_TransactionNo")
            );
            confirmedByTxnRef.put(txnRef, new ConfirmedVnpayOrder(userId, response));
            pendingByTxnRef.remove(txnRef);
            return response;
        }
    }

    private record PendingVnpayCheckout(Long userId, CheckoutRequest request, long amountVnd, LocalDateTime expiresAt) {
    }

    private record ConfirmedVnpayOrder(Long userId, CheckoutResponse response) {
    }
}
