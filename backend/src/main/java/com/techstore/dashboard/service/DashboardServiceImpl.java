package com.techstore.dashboard.service;

import com.techstore.common.exception.CatalogResourceNotFoundException;
import com.techstore.dashboard.dto.DashboardResponse;
import com.techstore.dashboard.dto.DashboardResponse.BranchRevenue;
import com.techstore.dashboard.dto.DashboardResponse.DayRevenue;
import com.techstore.dashboard.dto.DashboardResponse.LowStockItem;
import com.techstore.dashboard.dto.DashboardResponse.Summary;
import com.techstore.dashboard.dto.DashboardResponse.TopProduct;
import com.techstore.order.entity.OrderStatus;
import com.techstore.order.repository.OrderItemRepository;
import com.techstore.order.repository.OrderRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.repository.BranchRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * UC17 — Dashboard doanh thu (ADR-030). Mọi COUNT/SUM/GROUP BY chạy trong DB (không nạp đơn vào bộ nhớ);
 * Java chỉ bổ sung ngày trống và tính phần trăm. Chỉ đọc, không ghi audit.
 */
@Service
public class DashboardServiceImpl implements DashboardService {

    static final Set<Integer> ALLOWED_DAYS = Set.of(7, 30, 90);
    private static final int TOP_PRODUCTS_LIMIT = 5;
    private static final int LOW_STOCK_LIMIT = 10;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final UserRepository userRepository;
    private final InventoryRepository inventoryRepository;
    private final BranchRepository branchRepository;
    private final Clock clock;

    public DashboardServiceImpl(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
                                UserRepository userRepository, InventoryRepository inventoryRepository,
                                BranchRepository branchRepository, Clock clock) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.userRepository = userRepository;
        this.inventoryRepository = inventoryRepository;
        this.branchRepository = branchRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardResponse getDashboardSummary(Integer daysParam, Long branchId) {
        int days = daysParam == null ? 7 : daysParam;
        if (!ALLOWED_DAYS.contains(days)) {
            throw new IllegalArgumentException("Khoảng thời gian chỉ nhận 7, 30 hoặc 90 ngày");
        }
        if (branchId != null && !branchRepository.existsById(branchId)) {
            throw new CatalogResourceNotFoundException("Không tìm thấy chi nhánh: " + branchId);
        }

        // Kỳ hiện tại = [đầu ngày (hôm nay − days + 1), hiện tại]; kỳ trước = days ngày liền trước. Truy vấn dùng [from, to).
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate firstDay = now.toLocalDate().minusDays(days - 1L);
        LocalDateTime from = firstDay.atStartOfDay();
        LocalDateTime to = now.plusNanos(1); // bao gồm đúng thời điểm "hiện tại"
        LocalDateTime previousFrom = from.minusDays(days);

        Object[] current = first(orderRepository.sumAndCountByStatusCreatedBetween(OrderStatus.COMPLETED, from, to, branchId));
        Object[] previous = first(orderRepository.sumAndCountByStatusCreatedBetween(OrderStatus.COMPLETED, previousFrom, from, branchId));
        BigDecimal revenue = money(current[0]);
        long completedOrders = ((Number) current[1]).longValue();
        BigDecimal previousRevenue = money(previous[0]);

        long newOrders = orderRepository.countCreatedBetween(null, from, to, branchId);
        long cancelledOrders = orderRepository.countCreatedBetween(OrderStatus.CANCELLED, from, to, branchId);
        long pendingOrders = orderRepository.countByStatusInForDashboard(
                EnumSet.of(OrderStatus.PENDING, OrderStatus.CONFIRMED), branchId);
        long newCustomers = userRepository.countByRoleNameCreatedBetween("ROLE_CUSTOMER", from, to);
        long lowStockCount = inventoryRepository.countLowStock(ActiveStatus.ACTIVE, branchId);

        Summary summary = new Summary(
                revenue,
                previousRevenue,
                changePercent(revenue, previousRevenue),
                completedOrders,
                newOrders,
                pendingOrders,
                cancelledOrders,
                newCustomers,
                completedOrders == 0 ? null : revenue.divide(BigDecimal.valueOf(completedOrders), 0, RoundingMode.HALF_UP),
                lowStockCount);

        return new DashboardResponse(days, branchId, from, now, summary,
                revenueByDay(firstDay, days, from, to, branchId),
                revenueByBranch(from, to, branchId, revenue),
                topProducts(from, to, branchId),
                lowStock(branchId));
    }

    // ===================== Khối dữ liệu =====================

    /** Đủ mọi ngày trong kỳ; ngày không có đơn hoàn thành = 0. */
    private List<DayRevenue> revenueByDay(LocalDate firstDay, int days, LocalDateTime from, LocalDateTime to, Long branchId) {
        Map<LocalDate, Object[]> byDate = new HashMap<>();
        for (Object[] row : orderRepository.revenueByDay(OrderStatus.COMPLETED, from, to, branchId)) {
            byDate.put(toLocalDate(row[0]), row);
        }
        List<DayRevenue> result = new ArrayList<>(days);
        for (int i = 0; i < days; i++) {
            LocalDate date = firstDay.plusDays(i);
            Object[] row = byDate.get(date);
            result.add(row == null
                    ? new DayRevenue(date, BigDecimal.ZERO.setScale(2), 0)
                    : new DayRevenue(date, money(row[1]), ((Number) row[2]).longValue()));
        }
        return result;
    }

    /** Tỷ trọng theo chi nhánh, percent làm tròn 1 chữ số; không có doanh thu → danh sách rỗng. */
    private List<BranchRevenue> revenueByBranch(LocalDateTime from, LocalDateTime to, Long branchId, BigDecimal total) {
        if (total.signum() == 0) {
            return List.of();
        }
        List<BranchRevenue> result = new ArrayList<>();
        for (Object[] row : orderRepository.revenueByBranch(OrderStatus.COMPLETED, from, to, branchId)) {
            BigDecimal branchRevenue = money(row[2]);
            BigDecimal percent = branchRevenue.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
            result.add(new BranchRevenue(((Number) row[0]).longValue(), (String) row[1], branchRevenue,
                    ((Number) row[3]).longValue(), percent));
        }
        return result;
    }

    private List<TopProduct> topProducts(LocalDateTime from, LocalDateTime to, Long branchId) {
        List<TopProduct> result = new ArrayList<>();
        for (Object[] row : orderItemRepository.topProducts(OrderStatus.COMPLETED, from, to, branchId,
                PageRequest.of(0, TOP_PRODUCTS_LIMIT))) {
            result.add(new TopProduct(((Number) row[0]).longValue(), (String) row[1], (String) row[2],
                    ((Number) row[3]).longValue(), money(row[4])));
        }
        return result;
    }

    private List<LowStockItem> lowStock(Long branchId) {
        return inventoryRepository.findLowStock(ActiveStatus.ACTIVE, branchId, PageRequest.of(0, LOW_STOCK_LIMIT)).stream()
                .map(i -> new LowStockItem(i.getProduct().getId(), i.getProduct().getName(), i.getProduct().getSku(),
                        i.getBranch().getName(), i.getQuantity(), i.getMinStockAlert()))
                .toList();
    }

    // ===================== Helpers =====================

    /** null khi kỳ trước = 0; ngược lại (hiện tại − trước) / trước × 100, 1 chữ số thập phân. */
    static BigDecimal changePercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.signum() == 0) {
            return null;
        }
        return current.subtract(previous).multiply(HUNDRED).divide(previous, 1, RoundingMode.HALF_UP);
    }

    private static Object[] first(List<Object[]> rows) {
        return rows.isEmpty() ? new Object[]{BigDecimal.ZERO, 0L} : rows.get(0);
    }

    private static BigDecimal money(Object value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal v = value instanceof BigDecimal b ? b : new BigDecimal(value.toString());
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate d) {
            return d;
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (value instanceof LocalDateTime dt) {
            return dt.toLocalDate();
        }
        return LocalDate.parse(value.toString().substring(0, 10));
    }
}
