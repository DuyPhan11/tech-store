package com.techstore.product.repository;

import com.techstore.product.entity.Branch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface BranchRepository extends JpaRepository<Branch, Long> {
    Optional<Branch> findByName(String name);
    Optional<Branch> findFirstByNameOrderByIdAsc(String name);
    boolean existsByName(String name);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    /** Khóa dòng chi nhánh khi sửa/đổi trạng thái (sequence UC19, ADR-020). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Branch b where b.id = :id")
    Optional<Branch> findByIdForUpdate(@Param("id") Long id);

    /** Chi nhánh mà user đang làm quản lý, có khóa — gỡ quản lý khi chuyển chi nhánh / bị khóa (UC16, ADR-029). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Branch b where b.managerId = :userId order by b.id")
    java.util.List<Branch> findByManagerIdForUpdate(@Param("userId") Long userId);

    java.util.List<Branch> findByManagerId(Long managerId);
}
