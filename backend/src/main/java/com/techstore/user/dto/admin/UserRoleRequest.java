package com.techstore.user.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** PUT /api/admin/users/{id}/role (UC15, ADR-028). Chỉ đổi STAFF ↔ ADMIN. */
public record UserRoleRequest(
        @NotBlank(message = "Vui lòng chọn vai trò")
        @Pattern(regexp = "STAFF|ADMIN", message = "Vai trò phải là STAFF hoặc ADMIN")
        String role
) {
}
