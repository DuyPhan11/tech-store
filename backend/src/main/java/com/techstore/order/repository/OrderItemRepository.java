package com.techstore.order.repository;

import com.techstore.order.entity.OrderItem;
import com.techstore.order.entity.OrderStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    List<OrderItem> findByOrderId(Long orderId);

    /** Ảnh còn được snapshot đơn hàng tham chiếu thì không được xóa trên Cloudinary (BUSINESS_RULES §6). */
    boolean existsByProductImage(String productImage);

    /**
     * Top sản phẩm (UC17, ADR-030): [productId, tên snapshot, SKU snapshot, tổng số lượng, tổng thành tiền]
     * của đơn có trạng thái cho trước tạo trong [from, to); số lượng giảm dần → doanh thu giảm dần → productId.
     */
    @Query("SELECT p.id, MAX(oi.productName), MAX(oi.productSku), SUM(oi.quantity), COALESCE(SUM(oi.subtotalAmount), 0) "
            + "FROM OrderItem oi JOIN oi.order o JOIN oi.product p "
            + "WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to "
            + "AND (:branchId IS NULL OR o.branch.id = :branchId) "
            + "GROUP BY p.id ORDER BY SUM(oi.quantity) DESC, SUM(oi.subtotalAmount) DESC, p.id ASC")
    List<Object[]> topProducts(@Param("status") OrderStatus status,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to,
                               @Param("branchId") Long branchId,
                               Pageable pageable);
}
