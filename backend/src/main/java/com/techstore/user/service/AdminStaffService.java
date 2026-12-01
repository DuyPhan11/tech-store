package com.techstore.user.service;

import com.techstore.user.dto.staff.StaffCreateRequest;
import com.techstore.user.dto.staff.StaffPageResponse;
import com.techstore.user.dto.staff.StaffResponse;
import com.techstore.user.dto.staff.StaffUpdateRequest;

/** UC16 — Quản lý nhân viên (chỉ ADMIN, ADR-029). Khóa/mở khóa và đổi vai trò dùng AdminUserService (UC15). */
public interface AdminStaffService {

    StaffPageResponse list(String keyword, String role, Long branchId, String status, int page, int size);

    StaffResponse get(Long id);

    StaffResponse create(Long actorUserId, StaffCreateRequest request);

    StaffResponse update(Long actorUserId, Long id, StaffUpdateRequest request);
}
