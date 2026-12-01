package com.techstore.dashboard.controller;

import com.techstore.dashboard.dto.DashboardResponse;
import com.techstore.dashboard.service.DashboardService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** UC17 — Dashboard doanh thu (ROLE_STAFF, ADMIN kế thừa; ADR-030). Chỉ đọc. */
@RestController
@RequestMapping("/api/admin/dashboard")
@PreAuthorize("hasRole('STAFF')")
public class AdminDashboardController {

    private final DashboardService dashboardService;

    public AdminDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public DashboardResponse getDashboardSummary(@RequestParam(required = false) Integer days,
                                                 @RequestParam(required = false) Long branchId) {
        return dashboardService.getDashboardSummary(days, branchId);
    }
}
