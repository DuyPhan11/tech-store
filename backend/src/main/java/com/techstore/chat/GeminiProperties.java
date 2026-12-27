package com.techstore.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.gemini")
public record GeminiProperties(
        String apiKey,
        String model,
        Integer maxOutputTokens
) {
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String modelOrDefault() {
        return (model != null && !model.isBlank()) ? model.trim() : "gemini-3.5-flash-lite";
    }

    public int maxOutputTokensOrDefault() {
        return (maxOutputTokens != null && maxOutputTokens > 0) ? maxOutputTokens : 450;
    }
}
