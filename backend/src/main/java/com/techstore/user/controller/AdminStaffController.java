package com.techstore.user.controller;

import com.techstore.common.security.UserPrincipal;
import com.techstore.user.dto.staff.StaffCreateRequest;
import com.techstore.user.dto.staff.StaffPageResponse;
import com.techstore.user.dto.staff.StaffResponse;
import com.techstore.user.dto.staff.StaffUpdateRequest;
import com.techstore.user.service.AdminStaffService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** UC16 — Quản lý nhân viên (chỉ ROLE_ADMIN; ADR-029). Không có DELETE; khóa/đổi role dùng /api/admin/users (UC15). */
@RestController
@RequestMapping("/api/admin/staff")
@PreAuthorize("hasRole('ADMIN')")
public class AdminStaffController {

    private final AdminStaffService adminStaffService;

    public AdminStaffController(AdminStaffService adminStaffService) {
        this.adminStaffService = adminStaffService;
    }

    @GetMapping
    public StaffPageResponse list(@RequestParam(required = false) String q,
                                  @RequestParam(required = false) String role,
                                  @RequestParam(required = false) Long branchId,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return adminStaffService.list(q, role, branchId, status, page, size);
    }

    @GetMapping("/{id}")
    public StaffResponse get(@PathVariable Long id) {
        return adminStaffService.get(id);
    }

    @PostMapping
    public ResponseEntity<StaffResponse> create(@AuthenticationPrincipal UserPrincipal currentUser,
                                                @Valid @RequestBody StaffCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminStaffService.create(currentUser.getId(), request));
    }

    @PutMapping("/{id}")
    public StaffResponse update(@AuthenticationPrincipal UserPrincipal currentUser,
                                @PathVariable Long id,
                                @Valid @RequestBody StaffUpdateRequest request) {
        return adminStaffService.update(currentUser.getId(), id, request);
    }
}
