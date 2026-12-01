package com.techstore.user.repository;

import com.techstore.user.entity.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByName(String name);

    /**
     * Khóa dòng role (PESSIMISTIC_WRITE). Dòng ROLE_ADMIN dùng làm khóa tuần tự cho mọi thay đổi trạng thái/role
     * của người dùng (UC15, ADR-028) — chống hai admin cùng lúc làm hệ thống còn 0 ADMIN ACTIVE.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Role r WHERE r.name = :name")
    Optional<Role> findByNameForUpdate(@Param("name") String name);
}
