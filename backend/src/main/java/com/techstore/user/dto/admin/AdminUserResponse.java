package com.techstore.user.dto.admin;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Tài khoản cho màn quản trị (UC15, ADR-028). KHÔNG chứa mật khẩu/hash.
 * role = role cao nhất (ADMIN > STAFF > CUSTOMER), không có tiền tố ROLE_.
 */
public record AdminUserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String avatarUrl,
        String role,
        String status,
        LocalDateTime createdAt,
        long orderCount,
        BigDecimal totalSpent
) {
}
