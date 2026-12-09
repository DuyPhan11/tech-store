package com.techstore.wishlist.repository;

import com.techstore.wishlist.entity.Wishlist;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WishlistRepository extends JpaRepository<Wishlist, Long> {

    @Query("""
            SELECT w FROM Wishlist w
            JOIN FETCH w.product p
            LEFT JOIN FETCH p.brand
            WHERE w.user.id = :userId
              AND p.status = com.techstore.product.entity.ActiveStatus.ACTIVE
            ORDER BY w.createdAt DESC, w.id DESC
            """)
    List<Wishlist> findActiveByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId);

    @Query("""
            SELECT w.product.id FROM Wishlist w
            WHERE w.user.id = :userId
              AND w.product.status = com.techstore.product.entity.ActiveStatus.ACTIVE
            """)
    List<Long> findActiveProductIdsByUserId(@Param("userId") Long userId);

    Optional<Wishlist> findByUserIdAndProductId(Long userId, Long productId);

    void deleteByUserIdAndProductId(Long userId, Long productId);
}
