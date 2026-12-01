package com.techstore.user.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** PATCH /api/admin/users/{id}/status (UC15, ADR-028). */
public record UserStatusRequest(
        @NotBlank(message = "Vui lòng chọn trạng thái")
        @Pattern(regexp = "ACTIVE|LOCKED", message = "Trạng thái phải là ACTIVE hoặc LOCKED")
        String status
) {
}
