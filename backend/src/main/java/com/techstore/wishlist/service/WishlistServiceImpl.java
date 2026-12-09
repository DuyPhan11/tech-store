package com.techstore.wishlist.service;

import com.techstore.common.exception.AccountLockedException;
import com.techstore.common.exception.ProductNotFoundException;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Inventory;
import com.techstore.product.entity.Product;
import com.techstore.product.entity.ProductImage;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.product.repository.ProductImageRepository;
import com.techstore.product.repository.ProductRepository;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
import com.techstore.wishlist.dto.WishlistItemResponse;
import com.techstore.wishlist.entity.Wishlist;
import com.techstore.wishlist.repository.WishlistRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class WishlistServiceImpl implements WishlistService {

    private final WishlistRepository wishlistRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final InventoryRepository inventoryRepository;

    public WishlistServiceImpl(
            WishlistRepository wishlistRepository,
            UserRepository userRepository,
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            InventoryRepository inventoryRepository
    ) {
        this.wishlistRepository = wishlistRepository;
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<WishlistItemResponse> getMyWishlist(Long userId) {
        requireActiveUser(userId);
        return wishlistRepository.findActiveByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> getMyWishlistProductIds(Long userId) {
        requireActiveUser(userId);
        return wishlistRepository.findActiveProductIdsByUserId(userId);
    }

    @Override
    @Transactional
    public AddResult addProduct(Long userId, Long productId) {
        User user = requireActiveUser(userId);
        Product product = productRepository.findById(productId)
                .filter(p -> p.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new ProductNotFoundException("Không tìm thấy sản phẩm đang kinh doanh"));

        Optional<Wishlist> existing = wishlistRepository.findByUserIdAndProductId(userId, productId);
        if (existing.isPresent()) {
            return new AddResult(toResponse(existing.get()), false);
        }

        Wishlist saved = wishlistRepository.save(new Wishlist(user, product));
        return new AddResult(toResponse(saved), true);
    }

    @Override
    @Transactional
    public void removeProduct(Long userId, Long productId) {
        requireActiveUser(userId);
        wishlistRepository.deleteByUserIdAndProductId(userId, productId);
    }

    private User requireActiveUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ProductNotFoundException("Không tìm thấy người dùng"));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new AccountLockedException("Tài khoản của bạn đã bị khóa");
        }
        return user;
    }

    private WishlistItemResponse toResponse(Wishlist wishlist) {
        Product product = wishlist.getProduct();
        List<ProductImage> images = productImageRepository.findByProductIdOrderByDisplayOrderAsc(product.getId());
        String primaryImage = images.stream()
                .filter(ProductImage::isPrimary)
                .map(ProductImage::getImageUrl)
                .findFirst()
                .orElse(images.isEmpty() ? null : images.get(0).getImageUrl());

        List<Inventory> inventories = inventoryRepository.findByProductId(product.getId());
        boolean inStock = product.getStatus() == ActiveStatus.ACTIVE && inventories.stream()
                .anyMatch(inv -> inv.getBranch() != null
                        && inv.getBranch().getStatus() == ActiveStatus.ACTIVE
                        && inv.getQuantity() > 0);

        String brandName = product.getBrand() != null ? product.getBrand().getName() : null;
        return new WishlistItemResponse(
                wishlist.getId(),
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getSku(),
                primaryImage,
                brandName,
                product.getPrice(),
                inStock,
                wishlist.getCreatedAt()
        );
    }
}
