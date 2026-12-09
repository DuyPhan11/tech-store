package com.techstore.checkout.momo;

public record MomoCreateResponse(
        String payUrl,
        String orderId,
        String requestId,
        long amountVnd
) {
}
