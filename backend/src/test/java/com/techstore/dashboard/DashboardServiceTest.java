package com.techstore.dashboard;

import com.techstore.common.exception.CatalogResourceNotFoundException;
import com.techstore.dashboard.dto.DashboardResponse;
import com.techstore.dashboard.dto.DashboardResponse.DayRevenue;
import com.techstore.dashboard.service.DashboardService;
import com.techstore.order.entity.Order;
import com.techstore.order.entity.OrderItem;
import com.techstore.order.entity.OrderStatus;
import com.techstore.order.entity.PaymentMethod;
import com.techstore.order.entity.PaymentStatus;
import com.techstore.order.repository.OrderRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.entity.Brand;
import com.techstore.product.entity.Category;
import com.techstore.product.entity.Inventory;
import com.techstore.product.entity.Product;
import com.techstore.product.repository.BranchRepository;
import com.techstore.product.repository.BrandRepository;
import com.techstore.product.repository.CategoryRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.product.repository.ProductRepository;
import com.techstore.user.entity.Role;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.RoleRepository;
import com.techstore.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UC17 — Dashboard (ADR-030). H2 riêng, TẮT seed demo, Clock cố định 15/06/2030 12:00 → dữ liệu tự dựng với ngày cố định,
 * không phụ thuộc dữ liệu demo hay đơn do test khác tạo. Mỗi test rollback.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:uc17dash;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER",
        "app.demo.enabled=false"
})
@Import(DashboardServiceTest.FixedClockConfig.class)
@Transactional
class DashboardServiceTest {

    static final LocalDateTime NOW = LocalDateTime.of(2030, 6, 15, 12, 0);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedTestClock() {
            ZoneId zone = ZoneId.systemDefault();
            return Clock.fixed(NOW.atZone(zone).toInstant(), zone);
        }
    }

    @Autowired private DashboardService service;
    @Autowired private OrderRepository orderRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;

    private static final AtomicInteger SEQ = new AtomicInteger();

    private Branch branchA;
    private Branch branchB;
    private Branch branchOff;
    private Category category;
    private Brand brand;
    private User buyer;

    @BeforeEach
    void setUp() {
        String s = suffix();
        branchA = branchRepository.save(new Branch("Dash A " + s, null, "1 A", ActiveStatus.ACTIVE));
        branchB = branchRepository.save(new Branch("Dash B " + s, null, "2 B", ActiveStatus.ACTIVE));
        branchOff = branchRepository.save(new Branch("Dash Off " + s, null, "3 C", ActiveStatus.INACTIVE));
        category = categoryRepository.save(new Category("Cat " + s, "cat-" + s, null));
        brand = brandRepository.save(new Brand("Brand " + s, "brand-" + s, null));
        buyer = user("ROLE_CUSTOMER", LocalDateTime.of(2029, 1, 1, 0, 0)); // tạo ngoài mọi kỳ
    }

    // ===================== Dựng dữ liệu =====================

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Role role(String name) {
        return roleRepository.findByName(name).orElseGet(() -> roleRepository.save(new Role(name)));
    }

    private User user(String roleName, LocalDateTime createdAt) {
        User u = new User();
        u.setEmail("dash-" + suffix() + "@techstore.vn");
        u.setPhone("05" + String.format("%08d", SEQ.incrementAndGet()));
        u.setFullName("Dash " + roleName);
        u.setPassword("x");
        u.setStatus(UserStatus.ACTIVE);
        u.setRoles(new HashSet<>(Set.of(role(roleName))));
        u.setCreatedAt(createdAt);
        return userRepository.saveAndFlush(u);
    }

    private Product product(String name) {
        String s = suffix();
        return productRepository.save(new Product(category, brand, name, "p-" + s, "SKU-" + s.toUpperCase(),
                new BigDecimal("100000"), new BigDecimal("1"), null, null, ActiveStatus.ACTIVE));
    }

    /** Đơn 1 dòng hàng: (sản phẩm, số lượng, đơn giá) → final = qty × giá. */
    private Order order(Branch branch, OrderStatus status, LocalDateTime createdAt, Product p, int qty, String unitPrice) {
        BigDecimal price = new BigDecimal(unitPrice);
        BigDecimal total = price.multiply(BigDecimal.valueOf(qty));
        Order o = new Order();
        o.setOrderCode("DASH-" + suffix().toUpperCase());
        o.setUser(buyer);
        o.setBranch(branch);
        o.setRecipientName("Người nhận");
        o.setRecipientPhone("0900000000");
        o.setShippingAddress("1 Test");
        o.setTotalItemsAmount(total);
        o.setDiscountAmount(BigDecimal.ZERO);
        o.setFinalAmount(total);
        o.setStatus(status);
        o.setPaymentMethod(PaymentMethod.COD);
        o.setPaymentStatus(status == OrderStatus.COMPLETED ? PaymentStatus.PAID : PaymentStatus.UNPAID);
        o.setCreatedAt(createdAt);
        o.getItems().add(new OrderItem(o, p, "Snapshot " + p.getName(), p.getSku(), null, price, qty, total));
        return orderRepository.saveAndFlush(o);
    }

    private Order completed(Branch branch, LocalDateTime createdAt, String amount) {
        return order(branch, OrderStatus.COMPLETED, createdAt, product("P"), 1, amount);
    }

    private static BigDecimal vnd(String v) {
        return new BigDecimal(v).setScale(2);
    }

    // ===================== Doanh thu & phạm vi =====================

    @Test
    @DisplayName("Chỉ đơn COMPLETED trong kỳ tính doanh thu; CANCELLED/PENDING/SHIPPING/CONFIRMED và ngoài kỳ bị loại; đếm đơn mới/đã hủy/chờ xử lý")
    void onlyCompletedInRange() {
        completed(branchA, LocalDateTime.of(2030, 6, 10, 10, 0), "1000000");
        order(branchA, OrderStatus.CANCELLED, LocalDateTime.of(2030, 6, 11, 9, 0), product("C"), 1, "500000");
        order(branchA, OrderStatus.PENDING, LocalDateTime.of(2030, 6, 12, 9, 0), product("Pe"), 1, "200000");
        order(branchA, OrderStatus.SHIPPING, LocalDateTime.of(2030, 6, 12, 10, 0), product("S"), 1, "300000");
        order(branchA, OrderStatus.CONFIRMED, LocalDateTime.of(2030, 5, 1, 10, 0), product("Co"), 1, "400000"); // ngoài kỳ
        completed(branchA, LocalDateTime.of(2030, 5, 20, 10, 0), "9000000"); // ngoài cả kỳ trước
        completed(branchA, LocalDateTime.of(2030, 6, 15, 12, 30), "7000000"); // sau "hiện tại"

        DashboardResponse.Summary s = service.getDashboardSummary(7, null).summary();
        assertEquals(vnd("1000000"), s.revenue());
        assertEquals(1, s.completedOrders());
        assertEquals(4, s.newOrders(), "mọi trạng thái tạo trong kỳ");
        assertEquals(1, s.cancelledOrders());
        assertEquals(2, s.pendingOrders(), "PENDING + CONFIRMED hiện tại, không theo kỳ");
        assertEquals(new BigDecimal("1000000"), s.averageOrderValue());
    }

    @Test
    @DisplayName("Ranh giới: đúng 00:00 ngày đầu kỳ và đúng 'hiện tại' được tính; 23:59:59 hôm trước thuộc kỳ trước")
    void periodBoundaries() {
        completed(branchA, LocalDateTime.of(2030, 6, 9, 0, 0, 0), "100000");
        completed(branchA, NOW, "200000");
        completed(branchA, LocalDateTime.of(2030, 6, 8, 23, 59, 59), "400000");
        completed(branchA, LocalDateTime.of(2030, 6, 2, 0, 0, 0), "100000"); // đầu kỳ trước
        completed(branchA, LocalDateTime.of(2030, 6, 1, 23, 59, 59), "800000"); // trước kỳ trước

        DashboardResponse r = service.getDashboardSummary(7, null);
        assertEquals(LocalDateTime.of(2030, 6, 9, 0, 0), r.from());
        assertEquals(NOW, r.to());
        assertEquals(vnd("300000"), r.summary().revenue());
        assertEquals(vnd("500000"), r.summary().previousRevenue());
        assertEquals(new BigDecimal("-40.0"), r.summary().revenueChangePercent());
    }

    @Test
    @DisplayName("So sánh kỳ trước: tăng 50%; kỳ trước = 0 → revenueChangePercent null")
    void previousPeriodComparison() {
        completed(branchA, LocalDateTime.of(2030, 6, 12, 10, 0), "750000");
        completed(branchA, LocalDateTime.of(2030, 6, 5, 10, 0), "500000");
        assertEquals(new BigDecimal("50.0"), service.getDashboardSummary(7, null).summary().revenueChangePercent());

        // Chi nhánh B: chỉ có kỳ hiện tại → kỳ trước = 0 → null
        completed(branchB, LocalDateTime.of(2030, 6, 13, 10, 0), "300000");
        DashboardResponse.Summary b = service.getDashboardSummary(7, branchB.getId()).summary();
        assertEquals(vnd("0"), b.previousRevenue());
        assertNull(b.revenueChangePercent());
    }

    @Test
    @DisplayName("revenueByDay đủ số ngày (7/30/90), ngày trống = 0, đúng ngày có đơn")
    void revenueByDayFillsGaps() {
        completed(branchA, LocalDateTime.of(2030, 6, 10, 9, 0), "100000");
        completed(branchA, LocalDateTime.of(2030, 6, 10, 18, 0), "200000");
        completed(branchB, LocalDateTime.of(2030, 6, 15, 8, 0), "50000");

        List<DayRevenue> days = service.getDashboardSummary(7, null).revenueByDay();
        assertEquals(7, days.size());
        assertEquals(LocalDate.of(2030, 6, 9), days.get(0).date());
        assertEquals(LocalDate.of(2030, 6, 15), days.get(6).date());
        assertEquals(vnd("0"), days.get(0).revenue());
        assertEquals(0, days.get(0).orders());
        assertEquals(vnd("300000"), days.get(1).revenue());
        assertEquals(2, days.get(1).orders());
        assertEquals(vnd("50000"), days.get(6).revenue());

        assertEquals(30, service.getDashboardSummary(30, null).revenueByDay().size());
        assertEquals(90, service.getDashboardSummary(90, null).revenueByDay().size());
    }

    @Test
    @DisplayName("revenueByBranch: doanh thu giảm dần, percent tính ở server (tổng ≈ 100)")
    void revenueByBranchPercent() {
        completed(branchA, LocalDateTime.of(2030, 6, 10, 9, 0), "3000000");
        completed(branchB, LocalDateTime.of(2030, 6, 11, 9, 0), "1000000");
        completed(branchB, LocalDateTime.of(2030, 6, 11, 10, 0), "0.01").getId(); // không làm hỏng làm tròn

        List<DashboardResponse.BranchRevenue> branches = service.getDashboardSummary(7, null).revenueByBranch();
        assertEquals(2, branches.size());
        assertEquals(branchA.getId(), branches.get(0).branchId());
        assertEquals(new BigDecimal("75.0"), branches.get(0).percent());
        assertEquals(new BigDecimal("25.0"), branches.get(1).percent());
        assertEquals(2, branches.get(1).orders());
        BigDecimal sum = branches.stream().map(DashboardResponse.BranchRevenue::percent).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertTrue(sum.subtract(new BigDecimal("100")).abs().compareTo(new BigDecimal("0.2")) <= 0);
    }

    @Test
    @DisplayName("topProducts: theo số lượng giảm dần, tối đa 5, chỉ đơn COMPLETED trong kỳ, dùng snapshot tên")
    void topProductsOrderAndLimit() {
        Product[] ps = new Product[6];
        for (int i = 0; i < 6; i++) {
            ps[i] = product("SP" + i);
            order(branchA, OrderStatus.COMPLETED, LocalDateTime.of(2030, 6, 10, 9, i), ps[i], i + 1, "10000");
        }
        // đơn hủy với số lượng lớn của SP0 không được tính
        order(branchA, OrderStatus.CANCELLED, LocalDateTime.of(2030, 6, 11, 9, 0), ps[0], 100, "10000");
        // SP0 thêm 2 chiếc đã hoàn thành → tổng 3
        order(branchA, OrderStatus.COMPLETED, LocalDateTime.of(2030, 6, 12, 9, 0), ps[0], 2, "10000");

        List<DashboardResponse.TopProduct> top = service.getDashboardSummary(7, null).topProducts();
        assertEquals(5, top.size());
        assertEquals(ps[5].getId(), top.get(0).productId());
        assertEquals(6, top.get(0).quantity());
        assertEquals(vnd("60000"), top.get(0).revenue());
        assertEquals("Snapshot " + ps[5].getName(), top.get(0).productName());
        assertEquals(List.of(6L, 5L, 4L, 3L, 3L), top.stream().map(DashboardResponse.TopProduct::quantity).toList());
        assertTrue(top.stream().noneMatch(t -> t.productId().equals(ps[1].getId())), "SP1 (2 chiếc) nằm ngoài top 5");
    }

    @Test
    @DisplayName("lowStock: quantity ≤ min_stock_alert, bỏ chi nhánh INACTIVE, sắp tăng dần, tối đa 10; lowStockCount đếm đủ")
    void lowStockRules() {
        inventoryRepository.save(new Inventory(product("Đủ"), branchA, 6, 5));        // không sắp hết
        inventoryRepository.save(new Inventory(product("Bằng"), branchA, 5, 5));       // ≤ ngưỡng → có
        inventoryRepository.save(new Inventory(product("Hết"), branchB, 0, 5));        // có
        inventoryRepository.save(new Inventory(product("Off"), branchOff, 0, 5));      // chi nhánh INACTIVE → bỏ
        for (int i = 0; i < 10; i++) {
            inventoryRepository.save(new Inventory(product("Nhiều" + i), branchA, 1 + (i % 3), 5));
        }
        inventoryRepository.flush();

        DashboardResponse r = service.getDashboardSummary(7, null);
        assertEquals(12, r.summary().lowStockCount());
        assertEquals(10, r.lowStock().size());
        assertEquals(0, r.lowStock().get(0).quantity());
        assertEquals(branchB.getName(), r.lowStock().get(0).branchName());
        for (int i = 1; i < r.lowStock().size(); i++) {
            assertTrue(r.lowStock().get(i - 1).quantity() <= r.lowStock().get(i).quantity());
        }
        assertTrue(r.lowStock().stream().noneMatch(l -> l.branchName().equals(branchOff.getName())));

        DashboardResponse onlyB = service.getDashboardSummary(7, branchB.getId());
        assertEquals(1, onlyB.summary().lowStockCount());
        assertEquals(1, onlyB.lowStock().size());
    }

    @Test
    @DisplayName("newCustomers chỉ đếm ROLE_CUSTOMER tạo trong kỳ; không lọc theo chi nhánh")
    void newCustomersOnlyCustomers() {
        user("ROLE_CUSTOMER", LocalDateTime.of(2030, 6, 10, 9, 0));
        user("ROLE_CUSTOMER", LocalDateTime.of(2030, 6, 15, 11, 0));
        user("ROLE_CUSTOMER", LocalDateTime.of(2030, 6, 1, 9, 0)); // ngoài kỳ
        user("ROLE_STAFF", LocalDateTime.of(2030, 6, 12, 9, 0));   // không phải khách
        assertEquals(2, service.getDashboardSummary(7, null).summary().newCustomers());
        assertEquals(2, service.getDashboardSummary(7, branchB.getId()).summary().newCustomers());
    }

    @Test
    @DisplayName("Lọc branchId: doanh thu, số đơn, theo ngày, theo chi nhánh, top sản phẩm chỉ của chi nhánh đó")
    void branchFilter() {
        completed(branchA, LocalDateTime.of(2030, 6, 10, 9, 0), "1000000");
        completed(branchB, LocalDateTime.of(2030, 6, 10, 10, 0), "250000");
        order(branchB, OrderStatus.PENDING, LocalDateTime.of(2030, 6, 11, 10, 0), product("Pb"), 1, "1");

        DashboardResponse r = service.getDashboardSummary(7, branchB.getId());
        assertEquals(branchB.getId(), r.branchId());
        assertEquals(vnd("250000"), r.summary().revenue());
        assertEquals(1, r.summary().completedOrders());
        assertEquals(2, r.summary().newOrders());
        assertEquals(1, r.summary().pendingOrders());
        assertEquals(1, r.revenueByBranch().size());
        assertEquals(new BigDecimal("100.0"), r.revenueByBranch().get(0).percent());
        assertEquals(1, r.topProducts().size());
        assertEquals(vnd("250000"), r.revenueByDay().get(1).revenue());
    }

    @Test
    @DisplayName("Hệ thống rỗng → toàn 0 / danh sách rỗng / null, không lỗi")
    void emptySystem() {
        DashboardResponse r = service.getDashboardSummary(null, null);
        assertEquals(7, r.days());
        assertEquals(vnd("0"), r.summary().revenue());
        assertEquals(vnd("0"), r.summary().previousRevenue());
        assertNull(r.summary().revenueChangePercent());
        assertNull(r.summary().averageOrderValue());
        assertEquals(0, r.summary().completedOrders());
        assertEquals(0, r.summary().newOrders());
        assertEquals(0, r.summary().pendingOrders());
        assertEquals(0, r.summary().cancelledOrders());
        assertEquals(0, r.summary().newCustomers());
        assertEquals(0, r.summary().lowStockCount());
        assertEquals(7, r.revenueByDay().size());
        assertTrue(r.revenueByDay().stream().allMatch(d -> d.revenue().signum() == 0 && d.orders() == 0));
        assertTrue(r.revenueByBranch().isEmpty());
        assertTrue(r.topProducts().isEmpty());
        assertTrue(r.lowStock().isEmpty());
    }

    @Test
    @DisplayName("days không hợp lệ → IllegalArgumentException (400); chi nhánh không tồn tại → 404")
    void invalidInput() {
        for (int d : new int[]{0, 1, 14, 31, 365, -7}) {
            assertThrows(IllegalArgumentException.class, () -> service.getDashboardSummary(d, null));
        }
        assertThrows(CatalogResourceNotFoundException.class, () -> service.getDashboardSummary(7, 99999999L));
    }
}
