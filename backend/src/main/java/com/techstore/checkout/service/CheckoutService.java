package com.techstore.checkout.service;

import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;

import java.math.BigDecimal;

public interface CheckoutService {
    CheckoutResponse checkout(Long userId, CheckoutRequest request);

    BigDecimal validateAndQuoteForVnpay(Long userId, CheckoutRequest request);

    CheckoutResponse completeVnpayCheckout(Long userId, CheckoutRequest request, String vnpTransactionNo);

    CheckoutResponse completeMomoCheckout(Long userId, CheckoutRequest request, String momoTransId);
}
