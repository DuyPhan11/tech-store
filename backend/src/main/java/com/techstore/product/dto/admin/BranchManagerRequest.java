package com.techstore.product.dto.admin;

/** PUT /api/admin/branches/{id}/manager (UC16, ADR-029). managerId = null để gỡ quản lý. */
public record BranchManagerRequest(Long managerId) {
}
