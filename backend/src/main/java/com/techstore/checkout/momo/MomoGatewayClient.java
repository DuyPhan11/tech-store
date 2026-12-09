package com.techstore.checkout.momo;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

public interface MomoGatewayClient {
    JsonNode createTransaction(String endpoint, Map<String, Object> payload);
}
