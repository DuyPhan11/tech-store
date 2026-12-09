package com.techstore.checkout.momo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.common.storage.ImageStorageException;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@Component
public class HttpMomoGatewayClient implements MomoGatewayClient {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpMomoGatewayClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public JsonNode createTransaction(String endpoint, Map<String, Object> payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 500) {
                throw new ImageStorageException("Cổng MoMo Sandbox đang phản hồi lỗi (" + response.statusCode() + ")");
            }
            return objectMapper.readTree(response.body());
        } catch (ImageStorageException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ImageStorageException("Không thể kết nối tới cổng thanh toán MoMo Sandbox: " + ex.getMessage(), ex);
        }
    }
}
