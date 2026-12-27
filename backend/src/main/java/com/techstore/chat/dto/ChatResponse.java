package com.techstore.chat.dto;

import java.util.List;

public record ChatResponse(
        String reply,
        List<ChatProductSuggestion> suggestedProducts,
        boolean usedAi,
        List<String> quickReplies
) {
    public ChatResponse(String reply, List<ChatProductSuggestion> suggestedProducts, boolean usedAi) {
        this(reply, suggestedProducts, usedAi, List.of());
    }
}
