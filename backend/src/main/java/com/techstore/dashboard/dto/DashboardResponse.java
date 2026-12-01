package com.techstore.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Dashboard doanh thu (UC17, ADR-030). Doanh thu = tổng final_amount đơn COMPLETED theo created_at.
 * Không chứa dữ liệu cá nhân khách hàng.
 */
public record DashboardResponse(
        int days,
        Long branchId,
        LocalDateTime from,
        LocalDateTime to,
        Summary summary,
        List<DayRevenue> revenueByDay,
        List<BranchRevenue> revenueByBranch,
        List<TopProduct> topProducts,
        List<LowStockItem> lowStock
) {
    public record Summary(
            BigDecimal revenue,
            BigDecimal previousRevenue,
            BigDecimal revenueChangePercent,
            long completedOrders,
            long newOrders,
            long pendingOrders,
            long cancelledOrders,
            long newCustomers,
            BigDecimal averageOrderValue,
            long lowStockCount
    ) {
    }

    public record DayRevenue(LocalDate date, BigDecimal revenue, long orders) {
    }

    public record BranchRevenue(Long branchId, String branchName, BigDecimal revenue, long orders, BigDecimal percent) {
    }

    public record TopProduct(Long productId, String productName, String sku, long quantity, BigDecimal revenue) {
    }

    public record LowStockItem(Long productId, String productName, String sku, String branchName, int quantity, int minStockAlert) {
    }
}
