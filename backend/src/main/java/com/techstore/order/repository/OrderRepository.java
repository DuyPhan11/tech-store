package com.techstore.order.repository;

import com.techstore.order.entity.Order;
import com.techstore.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderCode(String orderCode);
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<Order> findByIdAndUserId(Long id, Long userId);
    Optional<Order> findByOrderCodeAndUserId(String orderCode, Long userId);

    /** Số đơn của chi nhánh theo nhóm trạng thái — dùng chặn vô hiệu hóa chi nhánh còn đơn chưa kết thúc (UC19). */
    long countByBranchIdAndStatusIn(Long branchId, Collection<OrderStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id AND o.user.id = :userId")
    Optional<Order> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    /** Khóa dòng đơn theo id cho quản trị (UC14, ADR-023) — cùng khóa với luồng khách hủy. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    /** Danh sách đơn cho quản trị: lọc trạng thái + từ khóa (mã đơn, tên/SĐT người nhận, đã lowercase + %...%). */
    @Query(value = "SELECT o FROM Order o WHERE (:status IS NULL OR o.status = :status) "
            + "AND (:pattern IS NULL OR LOWER(o.orderCode) LIKE :pattern OR LOWER(o.recipientName) LIKE :pattern "
            + "OR LOWER(o.recipientPhone) LIKE :pattern)",
            countQuery = "SELECT COUNT(o) FROM Order o WHERE (:status IS NULL OR o.status = :status) "
            + "AND (:pattern IS NULL OR LOWER(o.orderCode) LIKE :pattern OR LOWER(o.recipientName) LIKE :pattern "
            + "OR LOWER(o.recipientPhone) LIKE :pattern)")
    Page<Order> searchForAdmin(@Param("status") OrderStatus status, @Param("pattern") String pattern, Pageable pageable);

    /** Số đơn theo trạng thái với cùng điều kiện từ khóa — cho số đếm trên các tab (UC14). */
    @Query("SELECT o.status, COUNT(o) FROM Order o WHERE (:pattern IS NULL OR LOWER(o.orderCode) LIKE :pattern "
            + "OR LOWER(o.recipientName) LIKE :pattern OR LOWER(o.recipientPhone) LIKE :pattern) GROUP BY o.status")
    List<Object[]> countByStatusForAdmin(@Param("pattern") String pattern);

    // ===================== Dashboard UC17 (ADR-030): aggregate trong DB, khoảng [from, to) =====================

    /** [tổng final_amount, số đơn] của đơn có trạng thái cho trước, tạo trong [from, to), lọc chi nhánh (null = mọi chi nhánh). */
    @Query("SELECT COALESCE(SUM(o.finalAmount), 0), COUNT(o) FROM Order o WHERE o.status = :status "
            + "AND o.createdAt >= :from AND o.createdAt < :to AND (:branchId IS NULL OR o.branch.id = :branchId)")
    List<Object[]> sumAndCountByStatusCreatedBetween(@Param("status") OrderStatus status,
                                                     @Param("from") java.time.LocalDateTime from,
                                                     @Param("to") java.time.LocalDateTime to,
                                                     @Param("branchId") Long branchId);

    /** Số đơn tạo trong [from, to) (status null = mọi trạng thái), lọc chi nhánh. */
    @Query("SELECT COUNT(o) FROM Order o WHERE (:status IS NULL OR o.status = :status) "
            + "AND o.createdAt >= :from AND o.createdAt < :to AND (:branchId IS NULL OR o.branch.id = :branchId)")
    long countCreatedBetween(@Param("status") OrderStatus status,
                             @Param("from") java.time.LocalDateTime from,
                             @Param("to") java.time.LocalDateTime to,
                             @Param("branchId") Long branchId);

    /** Số đơn hiện đang ở các trạng thái cho trước (không theo kỳ), lọc chi nhánh. */
    @Query("SELECT COUNT(o) FROM Order o WHERE o.status IN :statuses AND (:branchId IS NULL OR o.branch.id = :branchId)")
    long countByStatusInForDashboard(@Param("statuses") Collection<OrderStatus> statuses, @Param("branchId") Long branchId);

    /** Doanh thu theo ngày đặt: [ngày, tổng final_amount, số đơn] — cast(... as LocalDate) chạy cả H2 và MySQL. */
    @Query("SELECT CAST(o.createdAt AS LocalDate), COALESCE(SUM(o.finalAmount), 0), COUNT(o) FROM Order o "
            + "WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to "
            + "AND (:branchId IS NULL OR o.branch.id = :branchId) GROUP BY CAST(o.createdAt AS LocalDate)")
    List<Object[]> revenueByDay(@Param("status") OrderStatus status,
                                @Param("from") java.time.LocalDateTime from,
                                @Param("to") java.time.LocalDateTime to,
                                @Param("branchId") Long branchId);

    /** Doanh thu theo chi nhánh: [branchId, branchName, tổng final_amount, số đơn], doanh thu giảm dần. */
    @Query("SELECT b.id, b.name, COALESCE(SUM(o.finalAmount), 0), COUNT(o) FROM Order o JOIN o.branch b "
            + "WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to "
            + "AND (:branchId IS NULL OR b.id = :branchId) GROUP BY b.id, b.name ORDER BY SUM(o.finalAmount) DESC, b.id ASC")
    List<Object[]> revenueByBranch(@Param("status") OrderStatus status,
                                   @Param("from") java.time.LocalDateTime from,
                                   @Param("to") java.time.LocalDateTime to,
                                   @Param("branchId") Long branchId);

    /**
     * Thống kê theo người dùng cho quản trị (UC15, ADR-028): [userId, số đơn (mọi trạng thái),
     * tổng final_amount của đơn COMPLETED].
     */
    @Query("SELECT o.user.id, COUNT(o), SUM(CASE WHEN o.status = :completed THEN o.finalAmount ELSE 0 END) "
            + "FROM Order o WHERE o.user.id IN :userIds GROUP BY o.user.id")
    List<Object[]> statsByUserIds(@Param("userIds") Collection<Long> userIds, @Param("completed") OrderStatus completed);

    /** Các đơn COMPLETED của user chứa productId và chưa từng tạo review (UC09). */
    @Query("SELECT DISTINCT o FROM Order o JOIN o.items i WHERE o.user.id = :userId AND o.status = 'COMPLETED' "
            + "AND i.product.id = :productId AND NOT EXISTS ("
            + "SELECT r.id FROM Review r WHERE r.user.id = :userId AND r.product.id = :productId AND r.order.id = o.id"
            + ") ORDER BY o.createdAt DESC")
    List<Order> findEligibleCompletedOrdersForReview(@Param("userId") Long userId, @Param("productId") Long productId);
}

