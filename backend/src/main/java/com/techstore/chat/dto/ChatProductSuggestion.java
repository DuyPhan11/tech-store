package com.techstore.chat.dto;

import java.math.BigDecimal;

public record ChatProductSuggestion(
        Long productId,
        String name,
        String slug,
        String brandName,
        BigDecimal priceVnd,
        String imageUrl,
        boolean inStock
) {
}
