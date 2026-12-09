package com.techstore.checkout.vnpay;

public record VnpayCreateResponse(
        String paymentUrl,
        String txnRef,
        long amountVnd
) {
}
