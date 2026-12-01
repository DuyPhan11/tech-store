package com.techstore.user.dto.staff;

import java.util.List;

/** Trang nhân viên (UC16, ADR-029). */
public record StaffPageResponse(
        List<StaffResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
