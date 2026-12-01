package com.techstore.user.dto.admin;

import java.util.List;

/** Trang tài khoản quản trị (UC15, ADR-028). */
public record AdminUserPageResponse(
        List<AdminUserResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
