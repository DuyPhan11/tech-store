package com.techstore.user.controller;

import com.techstore.common.security.UserPrincipal;
import com.techstore.user.dto.admin.AdminUserPageResponse;
import com.techstore.user.dto.admin.AdminUserResponse;
import com.techstore.user.dto.admin.UserRoleRequest;
import com.techstore.user.dto.admin.UserStatusRequest;
import com.techstore.user.service.AdminUserService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** UC15 — Quản trị người dùng & vai trò (chỉ ROLE_ADMIN; ADR-028). Không có DELETE. */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public AdminUserPageResponse list(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) String role,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        return adminUserService.list(q, role, status, page, size);
    }

    @GetMapping("/{id}")
    public AdminUserResponse get(@PathVariable Long id) {
        return adminUserService.get(id);
    }

    @PatchMapping("/{id}/status")
    public AdminUserResponse updateStatus(@AuthenticationPrincipal UserPrincipal currentUser,
                                          @PathVariable Long id,
                                          @Valid @RequestBody UserStatusRequest request) {
        return adminUserService.updateStatus(currentUser.getId(), id, request.status());
    }

    @PutMapping("/{id}/role")
    public AdminUserResponse updateRole(@AuthenticationPrincipal UserPrincipal currentUser,
                                        @PathVariable Long id,
                                        @Valid @RequestBody UserRoleRequest request) {
        return adminUserService.updateRole(currentUser.getId(), id, request.role());
    }
}
