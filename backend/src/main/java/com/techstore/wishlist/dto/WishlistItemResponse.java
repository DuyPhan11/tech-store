package com.techstore.wishlist.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WishlistItemResponse(
        Long id,
        Long productId,
        String productName,
        String productSlug,
        String productSku,
        String productImage,
        String brandName,
        BigDecimal priceVnd,
        boolean inStock,
        LocalDateTime createdAt
) {
}
