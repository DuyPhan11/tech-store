package com.techstore.checkout.vnpay;

import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;

import java.util.Map;

public interface VnpayService {
    VnpayCreateResponse createPaymentUrl(Long userId, CheckoutRequest request, String clientIp);

    CheckoutResponse confirmPayment(Long userId, Map<String, String> vnpParams);
}
