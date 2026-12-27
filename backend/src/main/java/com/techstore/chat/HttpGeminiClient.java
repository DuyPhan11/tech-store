package com.techstore.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.chat.dto.ChatMessageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
@EnableConfigurationProperties(GeminiProperties.class)
public class HttpGeminiClient implements GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(HttpGeminiClient.class);

    private static final List<String> FALLBACK_MODELS = List.of(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-flash-latest"
    );

    private final GeminiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpGeminiClient(GeminiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public Optional<String> generateReply(String systemInstruction, List<ChatMessageDto> history, String userMessage) {
        if (!properties.isConfigured()) {
            return Optional.empty();
        }

        String apiKey = properties.apiKey().trim();
        Set<String> modelsToTry = new LinkedHashSet<>();
        modelsToTry.add(properties.modelOrDefault());
        modelsToTry.addAll(FALLBACK_MODELS);

        List<Map<String, Object>> contents = new ArrayList<>();
        if (history != null) {
            for (ChatMessageDto msg : history) {
                if (msg == null || msg.text() == null || msg.text().isBlank()) continue;
                String role = "model".equalsIgnoreCase(msg.role()) ? "model" : "user";
                contents.add(Map.of(
                        "role", role,
                        "parts", List.of(Map.of("text", msg.text().trim()))
                ));
            }
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", userMessage))
        ));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("system_instruction", Map.of(
                "parts", List.of(Map.of("text", systemInstruction))
        ));
        body.put("contents", contents);
        body.put("generationConfig", Map.of(
                "temperature", 0.45,
                "maxOutputTokens", properties.maxOutputTokensOrDefault()
        ));

        String jsonPayload;
        try {
            jsonPayload = objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            log.warn("Không thể serialize payload Gemini: {}", ex.getMessage());
            return Optional.empty();
        }

        for (String model : modelsToTry) {
            try {
                String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                        + URLEncoder.encode(model, StandardCharsets.UTF_8)
                        + ":generateContent?key="
                        + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 401 || status == 403) {
                    log.warn("Gemini API từ chối API key (HTTP {}), bỏ qua thử model khác và dùng fallback.", status);
                    return Optional.empty();
                }
                if (status < 200 || status >= 300) {
                    log.warn("Gemini model '{}' trả về status {}, thử model dự phòng...", model, status);
                    continue;
                }

                JsonNode root = objectMapper.readTree(response.body());
                JsonNode candidates = root.path("candidates");
                if (candidates.isArray() && !candidates.isEmpty()) {
                    JsonNode parts = candidates.get(0).path("content").path("parts");
                    if (parts.isArray() && !parts.isEmpty()) {
                        String text = parts.get(0).path("text").asText("").trim();
                        if (!text.isEmpty()) {
                            return Optional.of(text);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Không thể gọi Gemini model '{}': {}", model, ex.getMessage());
            }
        }
        return Optional.empty();
    }
}
