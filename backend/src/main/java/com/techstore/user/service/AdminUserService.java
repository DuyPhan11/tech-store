package com.techstore.user.service;

import com.techstore.user.dto.admin.AdminUserPageResponse;
import com.techstore.user.dto.admin.AdminUserResponse;

/** UC15 — Quản trị người dùng & vai trò (chỉ ADMIN, ADR-028). Không có xóa. */
public interface AdminUserService {

    AdminUserPageResponse list(String keyword, String role, String status, int page, int size);

    AdminUserResponse get(Long id);

    AdminUserResponse updateStatus(Long actorUserId, Long targetId, String status);

    AdminUserResponse updateRole(Long actorUserId, Long targetId, String role);
}
