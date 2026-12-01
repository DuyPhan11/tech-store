package com.techstore.user.dto.staff;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;

/** Nhân viên cho màn quản trị (UC16, ADR-029). KHÔNG chứa mật khẩu/hash. role = STAFF | ADMIN. */
public record StaffResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String role,
        String status,
        Long branchId,
        String branchName,
        @JsonProperty("isBranchManager") boolean isBranchManager,
        LocalDateTime createdAt
) {
}
