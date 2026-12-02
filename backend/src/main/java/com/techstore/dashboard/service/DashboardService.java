package com.techstore.dashboard.service;

import com.techstore.dashboard.dto.DashboardResponse;

/** UC17 — Dashboard doanh thu (Staff/Admin, ADR-030). Chỉ đọc. */
public interface DashboardService {

    DashboardResponse getDashboardSummary(Integer days, Long branchId);
}
