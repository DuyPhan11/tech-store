package com.techstore.chat.dto;

import java.util.List;

public record ChatResponse(
        String reply,
        List<ChatProductSuggestion> suggestedProducts,
        boolean usedAi
) {
}
