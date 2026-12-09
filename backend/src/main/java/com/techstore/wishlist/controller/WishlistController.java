package com.techstore.wishlist.controller;

import com.techstore.common.security.UserPrincipal;
import com.techstore.wishlist.dto.WishlistItemResponse;
import com.techstore.wishlist.service.WishlistService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/wishlist")
@PreAuthorize("hasRole('CUSTOMER')")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @GetMapping
    public ResponseEntity<List<WishlistItemResponse>> getMyWishlist(
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ResponseEntity.ok(wishlistService.getMyWishlist(currentUser.getId()));
    }

    @GetMapping("/ids")
    public ResponseEntity<List<Long>> getMyWishlistIds(
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ResponseEntity.ok(wishlistService.getMyWishlistProductIds(currentUser.getId()));
    }

    @PostMapping("/{productId}")
    public ResponseEntity<WishlistItemResponse> addProduct(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long productId) {
        WishlistService.AddResult result = wishlistService.addProduct(currentUser.getId(), productId);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.item());
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> removeProduct(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Long productId) {
        wishlistService.removeProduct(currentUser.getId(), productId);
        return ResponseEntity.noContent().build();
    }
}
