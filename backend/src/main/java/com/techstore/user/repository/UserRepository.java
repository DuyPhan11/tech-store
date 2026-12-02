package com.techstore.user.repository;

import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByPhone(String phone);

    @Query("SELECT u FROM User u WHERE u.email = :identifier OR u.phone = :identifier")
    Optional<User> findByEmailOrPhone(@Param("identifier") String identifier);

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    /**
     * Danh sách tài khoản cho quản trị (UC15, ADR-028): pattern đã lowercase + %...% (null = bỏ qua),
     * roleName = "ROLE_X" (null = mọi role), status (null = mọi trạng thái).
     */
    @Query(value = "SELECT u FROM User u WHERE "
            + "(:pattern IS NULL OR LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern OR LOWER(u.phone) LIKE :pattern) "
            + "AND (:status IS NULL OR u.status = :status) "
            + "AND (:roleName IS NULL OR EXISTS (SELECT 1 FROM User u2 JOIN u2.roles r WHERE u2.id = u.id AND r.name = :roleName))",
            countQuery = "SELECT COUNT(u) FROM User u WHERE "
            + "(:pattern IS NULL OR LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern OR LOWER(u.phone) LIKE :pattern) "
            + "AND (:status IS NULL OR u.status = :status) "
            + "AND (:roleName IS NULL OR EXISTS (SELECT 1 FROM User u2 JOIN u2.roles r WHERE u2.id = u.id AND r.name = :roleName))")
    Page<User> searchForAdmin(@Param("pattern") String pattern, @Param("roleName") String roleName,
                              @Param("status") UserStatus status, Pageable pageable);

    /**
     * Danh sách nhân viên (UC16, ADR-029): tài khoản có một trong {@code roleNames} (ROLE_STAFF/ROLE_ADMIN),
     * lọc từ khóa (pattern lowercase %...%), chi nhánh và trạng thái (null = bỏ qua).
     */
    @Query(value = "SELECT u FROM User u WHERE "
            + "EXISTS (SELECT 1 FROM User u2 JOIN u2.roles r WHERE u2.id = u.id AND r.name IN :roleNames) "
            + "AND (:pattern IS NULL OR LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern OR LOWER(u.phone) LIKE :pattern) "
            + "AND (:branchId IS NULL OR u.branchId = :branchId) "
            + "AND (:status IS NULL OR u.status = :status)",
            countQuery = "SELECT COUNT(u) FROM User u WHERE "
            + "EXISTS (SELECT 1 FROM User u2 JOIN u2.roles r WHERE u2.id = u.id AND r.name IN :roleNames) "
            + "AND (:pattern IS NULL OR LOWER(u.fullName) LIKE :pattern OR LOWER(u.email) LIKE :pattern OR LOWER(u.phone) LIKE :pattern) "
            + "AND (:branchId IS NULL OR u.branchId = :branchId) "
            + "AND (:status IS NULL OR u.status = :status)")
    Page<User> searchStaff(@Param("roleNames") java.util.Collection<String> roleNames, @Param("pattern") String pattern,
                           @Param("branchId") Long branchId, @Param("status") UserStatus status, Pageable pageable);

    boolean existsByEmailIgnoreCase(String email);

    /** Số tài khoản có role cho trước được tạo trong [from, to) — khách hàng mới (UC17, ADR-030). */
    @Query("SELECT COUNT(DISTINCT u.id) FROM User u JOIN u.roles r WHERE r.name = :roleName "
            + "AND u.createdAt >= :from AND u.createdAt < :to")
    long countByRoleNameCreatedBetween(@Param("roleName") String roleName,
                                       @Param("from") java.time.LocalDateTime from,
                                       @Param("to") java.time.LocalDateTime to);

    /** Khóa dòng user đích khi đổi trạng thái/role (ADR-028). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /** Số tài khoản có role và trạng thái cho trước — dùng đếm ADMIN ACTIVE sau khi đã giữ khóa tuần tự. */
    @Query("SELECT COUNT(DISTINCT u.id) FROM User u JOIN u.roles r WHERE r.name = :roleName AND u.status = :status")
    long countByRoleNameAndStatus(@Param("roleName") String roleName, @Param("status") UserStatus status);
}
