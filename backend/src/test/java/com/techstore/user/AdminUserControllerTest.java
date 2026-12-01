package com.techstore.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.auth.dto.LoginResponse;
import com.techstore.common.audit.AuditLog;
import com.techstore.common.audit.AuditLogRepository;
import com.techstore.common.exception.UserManagementConflictException;
import com.techstore.order.OrderTestFixtures;
import com.techstore.order.OrderTestFixtures.Scenario;
import com.techstore.order.entity.OrderStatus;
import com.techstore.order.entity.PaymentMethod;
import com.techstore.order.entity.PaymentStatus;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
import com.techstore.user.service.AdminUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC15 — Quản trị người dùng & vai trò (ADR-028). Mỗi test chạy trong transaction và rollback. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminUserControllerTest {

    private static final String BASE = "/api/admin/users";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private AdminUserService adminUserService;
    @Autowired private UserTestSupport users;
    @Autowired private OrderTestFixtures fixtures;

    private String adminToken;
    private String staffToken;
    private String customerToken;
    private User admin;
    private User staff;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin@techstore.vn", "Admin@123");
        staffToken = login("staff@techstore.vn", "Staff@123");
        customerToken = login("customer@techstore.vn", "Customer@123");
        admin = userRepository.findByEmail("admin@techstore.vn").orElseThrow();
        staff = userRepository.findByEmail("staff@techstore.vn").orElseThrow();
    }

    // ===================== Helpers =====================

    private String login(String identifier, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), LoginResponse.class).getAccessToken();
    }

    private ResultActions getAs(String token, String url) throws Exception {
        var b = get(url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b);
    }

    private ResultActions setStatus(String token, Long id, String value) throws Exception {
        var b = patch(BASE + "/" + id + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":" + (value == null ? "null" : "\"" + value + "\"") + "}");
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b);
    }

    private ResultActions setRole(String token, Long id, String value) throws Exception {
        var b = put(BASE + "/" + id + "/role").contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":" + (value == null ? "null" : "\"" + value + "\"") + "}");
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b);
    }

    private long auditCount() {
        return auditLogRepository.countByEntityName("users");
    }

    private AuditLog lastAudit() {
        List<AuditLog> logs = auditLogRepository.findByEntityNameOrderByIdAsc("users");
        return logs.get(logs.size() - 1);
    }

    // ===================== Danh sách / chi tiết =====================

    @Test
    @DisplayName("Lọc q/role/status, phân trang, sắp mới nhất trước; orderCount/totalSpent đúng; không lộ password")
    void listFilterSearchPaginate() throws Exception {
        String tag = "U15" + UUID.randomUUID().toString().substring(0, 6);
        User c = users.newUser("ROLE_CUSTOMER", tag + " Khách");
        User s = users.newUser("ROLE_STAFF", tag + " NhânViên");
        User a = users.newUser("ROLE_ADMIN", tag + " QuảnTrị");
        Scenario sc = fixtures.scenario(10);
        fixtures.order(sc, c, OrderStatus.COMPLETED, PaymentMethod.COD, PaymentStatus.PAID, 1, "N", "0900000001");
        fixtures.order(sc, c, OrderStatus.PENDING, PaymentMethod.COD, PaymentStatus.UNPAID, 2, "N", "0900000002");

        MvcResult res = getAs(adminToken, BASE + "?q=" + tag.toLowerCase())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(a.getId()))
                .andReturn();
        String body = res.getResponse().getContentAsString();
        assertFalse(body.toLowerCase().contains("password"), "không lộ password");
        assertFalse(body.contains("$2a$"), "không lộ hash BCrypt");

        getAs(adminToken, BASE + "?q=" + c.getEmail())
                .andExpect(jsonPath("$.items[0].role").value("CUSTOMER"))
                .andExpect(jsonPath("$.items[0].orderCount").value(2))
                .andExpect(jsonPath("$.items[0].totalSpent").value(1000000))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"));
        getAs(adminToken, BASE + "?q=" + s.getPhone()).andExpect(jsonPath("$.items[0].id").value(s.getId()));

        getAs(adminToken, BASE + "?q=" + tag + "&role=staff")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].role").value("STAFF"))
                .andExpect(jsonPath("$.items[0].orderCount").value(0))
                .andExpect(jsonPath("$.items[0].totalSpent").value(0));
        getAs(adminToken, BASE + "?q=" + tag + "&size=2&page=1")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(c.getId()))
                .andExpect(jsonPath("$.totalPages").value(2));

        setStatus(adminToken, c.getId(), "LOCKED").andExpect(status().isOk());
        getAs(adminToken, BASE + "?q=" + tag + "&status=LOCKED")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(c.getId()));

        getAs(adminToken, BASE + "/" + s.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(s.getEmail()))
                .andExpect(jsonPath("$.password").doesNotExist());

        for (String bad : new String[]{"?role=SUPER", "?status=BANNED", "?size=0", "?size=101", "?page=-1", "?page=x"}) {
            getAs(adminToken, BASE + bad).andExpect(status().isBadRequest());
        }
        getAs(adminToken, BASE + "/99999999").andExpect(status().isNotFound());
    }

    // ===================== Khóa / mở khóa =====================

    @Test
    @DisplayName("Khóa/mở khóa ghi audit USER_LOCKED/USER_UNLOCKED; đặt giống hiện tại → 200 không audit")
    void lockAndUnlock() throws Exception {
        User c = users.newUser("ROLE_CUSTOMER", "Khóa");
        long before = auditCount();

        setStatus(adminToken, c.getId(), "LOCKED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOCKED"));
        AuditLog log = lastAudit();
        assertEquals("USER_LOCKED", log.getAction());
        assertEquals(admin.getId(), log.getUserId());
        assertEquals(c.getId(), log.getEntityId());
        JsonNode d = objectMapper.readTree(log.getDetails());
        assertEquals("ACTIVE", d.get("fromStatus").asText());
        assertEquals("LOCKED", d.get("toStatus").asText());

        setStatus(adminToken, c.getId(), "LOCKED").andExpect(status().isOk()); // giống hiện tại
        assertEquals(before + 1, auditCount());

        setStatus(adminToken, c.getId(), "ACTIVE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertEquals("USER_UNLOCKED", lastAudit().getAction());
        assertEquals(before + 2, auditCount());

        setStatus(adminToken, c.getId(), "BANNED").andExpect(status().isBadRequest());
        setStatus(adminToken, c.getId(), null).andExpect(status().isBadRequest());
        setStatus(adminToken, 99999999L, "LOCKED").andExpect(status().isNotFound());
        assertEquals(before + 2, auditCount(), "lỗi không ghi audit");
    }

    // ===================== Vai trò =====================

    @Test
    @DisplayName("Đổi STAFF → ADMIN → STAFF ghi USER_ROLE_CHANGED; đặt giống hiện tại → 200 không audit")
    void changeRoleStaffAdmin() throws Exception {
        User s = users.newUser("ROLE_STAFF", "Role");
        long before = auditCount();

        setRole(adminToken, s.getId(), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        JsonNode d = objectMapper.readTree(lastAudit().getDetails());
        assertEquals("USER_ROLE_CHANGED", lastAudit().getAction());
        assertEquals("STAFF", d.get("fromRole").asText());
        assertEquals("ADMIN", d.get("toRole").asText());
        assertEquals(Set.of("ROLE_ADMIN"), roleNames(s.getId()));

        setRole(adminToken, s.getId(), "ADMIN").andExpect(status().isOk());
        assertEquals(before + 1, auditCount());

        setRole(adminToken, s.getId(), "STAFF")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));
        assertEquals(Set.of("ROLE_STAFF"), roleNames(s.getId()));
        assertEquals(before + 2, auditCount());
    }

    private Set<String> roleNames(Long id) {
        return userRepository.findById(id).orElseThrow().getRoles().stream()
                .map(r -> r.getName()).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    @DisplayName("Đổi role tài khoản CUSTOMER → 409; role không hợp lệ → 400; không ghi audit")
    void customerRoleRejected() throws Exception {
        User c = users.newUser("ROLE_CUSTOMER", "Cust");
        long before = auditCount();
        setRole(adminToken, c.getId(), "STAFF")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("khách hàng")));
        setRole(adminToken, c.getId(), "ADMIN").andExpect(status().isConflict());
        setRole(adminToken, c.getId(), "CUSTOMER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.role").exists());
        setRole(adminToken, 99999999L, "STAFF").andExpect(status().isNotFound());
        assertEquals(Set.of("ROLE_CUSTOMER"), roleNames(c.getId()));
        assertEquals(before, auditCount());
    }

    // ===================== Tự bảo vệ / ADMIN cuối =====================

    @Test
    @DisplayName("Admin tự khóa / tự đổi role → 409; đặt lại đúng trạng thái của mình → 200 không đổi")
    void selfProtection() throws Exception {
        long before = auditCount();
        setStatus(adminToken, admin.getId(), "LOCKED")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("chính mình")));
        setRole(adminToken, admin.getId(), "STAFF")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("chính mình")));
        setStatus(adminToken, admin.getId(), "ACTIVE").andExpect(status().isOk());
        setRole(adminToken, admin.getId(), "ADMIN").andExpect(status().isOk());
        assertEquals(UserStatus.ACTIVE, userRepository.findById(admin.getId()).orElseThrow().getStatus());
        assertEquals(before, auditCount());
    }

    @Test
    @DisplayName("Khóa / hạ quyền ADMIN ACTIVE cuối cùng → 409; còn admin khác thì làm được")
    void lastActiveAdminProtected() {
        users.lockOtherActiveAdmins(Set.of(admin.getId()));
        // actor là staff (bỏ qua phân quyền controller) để chạm đúng quy tắc "ADMIN cuối", không dính quy tắc tự bảo vệ
        UserManagementConflictException lock = assertThrows(UserManagementConflictException.class,
                () -> adminUserService.updateStatus(staff.getId(), admin.getId(), "LOCKED"));
        assertTrue(lock.getMessage().contains("cuối cùng"));
        assertThrows(UserManagementConflictException.class,
                () -> adminUserService.updateRole(staff.getId(), admin.getId(), "STAFF"));

        User second = users.newUser("ROLE_ADMIN", "Admin2");
        assertEquals("STAFF", adminUserService.updateRole(staff.getId(), second.getId(), "STAFF").role());
        User third = users.newUser("ROLE_ADMIN", "Admin3");
        assertEquals("LOCKED", adminUserService.updateStatus(staff.getId(), third.getId(), "LOCKED").status());
        // ADMIN đã LOCKED thì hạ quyền không làm giảm số ADMIN ACTIVE → cho phép
        assertEquals("STAFF", adminUserService.updateRole(staff.getId(), third.getId(), "STAFF").role());
    }

    // ===================== Hiệu lực tức thì / phân quyền =====================

    @Test
    @DisplayName("STAFF → ADMIN có hiệu lực ngay ở request kế tiếp với cùng token")
    void promotionTakesEffectImmediately() throws Exception {
        User s = users.newUser("ROLE_STAFF", "Promote");
        String token = login(s.getEmail(), UserTestSupport.PASSWORD);
        getAs(token, BASE).andExpect(status().isForbidden());
        setRole(adminToken, s.getId(), "ADMIN").andExpect(status().isOk());
        getAs(token, BASE).andExpect(status().isOk());
        setRole(adminToken, s.getId(), "STAFF").andExpect(status().isOk());
        getAs(token, BASE).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("RBAC: không token 401; STAFF/CUSTOMER 403; DELETE → 405")
    void rbac() throws Exception {
        User c = users.newUser("ROLE_CUSTOMER", "Rbac");
        getAs(null, BASE).andExpect(status().isUnauthorized());
        setStatus(null, c.getId(), "LOCKED").andExpect(status().isUnauthorized());
        getAs(staffToken, BASE).andExpect(status().isForbidden());
        getAs(customerToken, BASE).andExpect(status().isForbidden());
        setStatus(staffToken, c.getId(), "LOCKED").andExpect(status().isForbidden());
        setRole(staffToken, staff.getId(), "ADMIN").andExpect(status().isForbidden());
        mockMvc.perform(delete(BASE + "/" + c.getId()).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());
        assertEquals(UserStatus.ACTIVE, userRepository.findById(c.getId()).orElseThrow().getStatus());
        assertEquals(Set.of("ROLE_STAFF"), roleNames(staff.getId()));
    }
}
