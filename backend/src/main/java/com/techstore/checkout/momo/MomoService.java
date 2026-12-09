package com.techstore.checkout.momo;

import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;

import java.util.Map;

public interface MomoService {
    MomoCreateResponse createPayment(Long userId, CheckoutRequest request);

    CheckoutResponse confirmPayment(Long userId, Map<String, String> momoParams);
}
