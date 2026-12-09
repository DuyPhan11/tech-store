package com.techstore.wishlist.service;

import com.techstore.wishlist.dto.WishlistItemResponse;

import java.util.List;

public interface WishlistService {
    record AddResult(WishlistItemResponse item, boolean created) {
    }

    List<WishlistItemResponse> getMyWishlist(Long userId);

    List<Long> getMyWishlistProductIds(Long userId);

    AddResult addProduct(Long userId, Long productId);

    void removeProduct(Long userId, Long productId);
}
