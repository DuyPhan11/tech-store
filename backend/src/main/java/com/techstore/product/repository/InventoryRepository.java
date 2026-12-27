package com.techstore.product.repository;

import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Inventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    List<Inventory> findByProductId(Long productId);
    Optional<Inventory> findByProductIdAndBranchId(Long productId, Long branchId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Inventory i WHERE i.product.id = :productId AND i.branch.id = :branchId")
    Optional<Inventory> findByProductIdAndBranchIdForUpdate(@Param("productId") Long productId, @Param("branchId") Long branchId);

    /**
     * Danh sách tồn quản trị (UC18): lọc chi nhánh, danh mục (bao gồm danh mục con), hãng và từ khóa tên/SKU.
     */
    @Query("SELECT i FROM Inventory i JOIN FETCH i.product p JOIN FETCH p.category c LEFT JOIN c.parent cp "
            + "JOIN FETCH p.brand br JOIN FETCH i.branch b "
            + "WHERE (:branchId IS NULL OR b.id = :branchId) "
            + "AND (:categoryId IS NULL OR c.id = :categoryId OR cp.id = :categoryId) "
            + "AND (:brandId IS NULL OR br.id = :brandId) "
            + "AND (:pattern IS NULL OR LOWER(p.name) LIKE :pattern OR LOWER(p.sku) LIKE :pattern) "
            + "ORDER BY p.name ASC, b.id ASC")
    List<Inventory> searchForAdmin(@Param("branchId") Long branchId,
                                   @Param("categoryId") Long categoryId,
                                   @Param("brandId") Long brandId,
                                   @Param("pattern") String pattern);

    /** Tổng tồn theo sản phẩm ở các chi nhánh có trạng thái cho trước (UC11, chỉ đọc). Mỗi phần tử: [productId, sum]. */
    @Query("SELECT i.product.id, SUM(i.quantity) FROM Inventory i WHERE i.branch.status = :status GROUP BY i.product.id")
    List<Object[]> sumQuantityGroupByProductId(@Param("status") ActiveStatus status);

    /** Dòng tồn sắp hết (quantity ≤ min_stock_alert) ở chi nhánh có trạng thái cho trước — dashboard UC17 (ADR-030). */
    @Query("SELECT i FROM Inventory i JOIN FETCH i.product p JOIN FETCH i.branch b "
            + "WHERE i.quantity <= i.minStockAlert AND b.status = :branchStatus AND (:branchId IS NULL OR b.id = :branchId) "
            + "ORDER BY i.quantity ASC, p.name ASC, i.id ASC")
    List<Inventory> findLowStock(@Param("branchStatus") ActiveStatus branchStatus, @Param("branchId") Long branchId,
                                 org.springframework.data.domain.Pageable pageable);

    @Query("SELECT COUNT(i) FROM Inventory i WHERE i.quantity <= i.minStockAlert AND i.branch.status = :branchStatus "
            + "AND (:branchId IS NULL OR i.branch.id = :branchId)")
    long countLowStock(@Param("branchStatus") ActiveStatus branchStatus, @Param("branchId") Long branchId);
}
