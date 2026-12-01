package com.techstore.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.common.audit.AuditLog;
import com.techstore.common.audit.AuditLogRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.repository.BranchRepository;
import com.techstore.auth.dto.LoginResponse;
import com.techstore.user.entity.User;
import com.techstore.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC16 — Quản lý nhân viên (ADR-029). Mỗi test chạy trong transaction và rollback. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminStaffControllerTest {

    private static final String BASE = "/api/admin/staff";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserTestSupport users;

    private String adminToken;
    private String staffToken;
    private String customerToken;
    private Branch branchA;
    private Branch branchB;
    private Branch branchOff;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin@techstore.vn", "Admin@123");
        staffToken = login("staff@techstore.vn", "Staff@123");
        customerToken = login("customer@techstore.vn", "Customer@123");
        String s = UUID.randomUUID().toString().substring(0, 6);
        branchA = branchRepository.save(new Branch("CN A " + s, null, "1 A, TP.HCM", ActiveStatus.ACTIVE));
        branchB = branchRepository.save(new Branch("CN B " + s, null, "2 B, Hà Nội", ActiveStatus.ACTIVE));
        branchOff = branchRepository.save(new Branch("CN Off " + s, null, "3 C, Đà Nẵng", ActiveStatus.INACTIVE));
    }

    // ===================== Helpers =====================

    private String login(String identifier, String password) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readValue(r.getResponse().getContentAsString(), LoginResponse.class).getAccessToken();
    }

    private static String randomPhone() {
        return "07" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
    }

    private Map<String, Object> createBody(String role, Long branchId) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> b = new HashMap<>();
        b.put("fullName", "Nhân viên " + s);
        b.put("email", "st-" + s + "@techstore.vn");
        b.put("phone", randomPhone());
        b.put("password", "Matkhau123");
        b.put("role", role);
        b.put("branchId", branchId);
        return b;
    }

    private ResultActions send(String method, String url, String token, Object body) throws Exception {
        var b = switch (method) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> throw new IllegalArgumentException(method);
        };
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions getAs(String token, String url) throws Exception {
        var b = get(url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b);
    }

    private JsonNode json(ResultActions a) throws Exception {
        return objectMapper.readTree(a.andReturn().getResponse().getContentAsString());
    }

    private long auditCount() {
        return auditLogRepository.countByEntityName("users");
    }

    private AuditLog lastAudit() {
        List<AuditLog> logs = auditLogRepository.findByEntityNameOrderByIdAsc("users");
        return logs.get(logs.size() - 1);
    }

    private Map<String, Object> updateBody(String fullName, String phone, Long branchId) {
        Map<String, Object> b = new HashMap<>();
        b.put("fullName", fullName);
        b.put("phone", phone);
        b.put("branchId", branchId);
        return b;
    }

    // ===================== Tạo =====================

    @Test
    @DisplayName("Tạo STAFF: 201, email lowercase, không lộ mật khẩu, lưu BCrypt, đăng nhập được, audit STAFF_CREATED không chứa mật khẩu")
    void createStaff() throws Exception {
        Map<String, Object> body = createBody("STAFF", branchA.getId());
        String email = (String) body.get("email");
        body.put("email", "  " + email.toUpperCase() + " ");
        long before = auditCount();

        MvcResult r = send("POST", BASE, adminToken, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.branchId").value(branchA.getId()))
                .andExpect(jsonPath("$.branchName").value(branchA.getName()))
                .andExpect(jsonPath("$.isBranchManager").value(false))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn();
        String resBody = r.getResponse().getContentAsString();
        assertFalse(resBody.contains("Matkhau123"));
        assertFalse(resBody.contains("$2a$"));

        User saved = userRepository.findByEmail(email).orElseThrow();
        assertTrue(saved.getPassword().startsWith("$2"), "mật khẩu lưu BCrypt");
        assertTrue(passwordEncoder.matches("Matkhau123", saved.getPassword()));
        assertNotNull(login(email, "Matkhau123"), "đăng nhập được bằng mật khẩu ban đầu");

        assertEquals(before + 1, auditCount());
        AuditLog log = lastAudit();
        assertEquals("STAFF_CREATED", log.getAction());
        assertEquals(saved.getId(), log.getEntityId());
        assertFalse(log.getDetails().contains("Matkhau123"));
        assertFalse(log.getDetails().toLowerCase().contains("password"));
    }

    @Test
    @DisplayName("Tạo ADMIN không cần chi nhánh (branchId null)")
    void createAdminWithoutBranch() throws Exception {
        send("POST", BASE, adminToken, createBody("ADMIN", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.branchId").value(nullValue()));
    }

    @Test
    @DisplayName("Trùng email / SĐT (kể cả của khách hàng) → 409, không tạo, không audit")
    void duplicates() throws Exception {
        long before = auditCount();
        long count = userRepository.count();
        Map<String, Object> dupEmail = createBody("STAFF", branchA.getId());
        dupEmail.put("email", "CUSTOMER@techstore.vn");
        send("POST", BASE, adminToken, dupEmail)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Email")));
        Map<String, Object> dupPhone = createBody("STAFF", branchA.getId());
        dupPhone.put("phone", "0903456789"); // SĐT của customer demo
        send("POST", BASE, adminToken, dupPhone)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Số điện thoại")));
        assertEquals(count, userRepository.count());
        assertEquals(before, auditCount());
    }

    @Test
    @DisplayName("Validation → 400: email/SĐT/mật khẩu/họ tên/vai trò sai, STAFF thiếu chi nhánh")
    void validation() throws Exception {
        Object[][] cases = {
                {"email", "khong-phai-email"}, {"email", ""}, {"phone", "12345"}, {"phone", "0912abc456"},
                {"password", "abcdefgh"}, {"password", "12345678"}, {"password", "abc12"}, {"password", ""},
                {"fullName", ""}, {"fullName", "x".repeat(101)}, {"role", "CUSTOMER"}, {"role", ""},
        };
        long before = auditCount();
        for (Object[] c : cases) {
            Map<String, Object> b = createBody("STAFF", branchA.getId());
            b.put((String) c[0], c[1]);
            send("POST", BASE, adminToken, b)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors." + c[0]).exists());
        }
        send("POST", BASE, adminToken, createBody("STAFF", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("chi nhánh")));
        assertEquals(before, auditCount());
    }

    @Test
    @DisplayName("Chi nhánh không tồn tại → 404; INACTIVE → 409")
    void branchRules() throws Exception {
        send("POST", BASE, adminToken, createBody("STAFF", 99999999L)).andExpect(status().isNotFound());
        send("POST", BASE, adminToken, createBody("STAFF", branchOff.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("ngừng hoạt động")));
        send("POST", BASE, adminToken, createBody("ADMIN", branchOff.getId())).andExpect(status().isConflict());
    }

    // ===================== Danh sách / chi tiết =====================

    @Test
    @DisplayName("Danh sách chỉ STAFF/ADMIN; lọc q/role/branchId/status, phân trang; chi tiết khách → 404")
    void listAndGet() throws Exception {
        String tag = "LST" + UUID.randomUUID().toString().substring(0, 6);
        Map<String, Object> s1 = createBody("STAFF", branchA.getId());
        s1.put("fullName", tag + " Một");
        Map<String, Object> s2 = createBody("STAFF", branchB.getId());
        s2.put("fullName", tag + " Hai");
        Map<String, Object> a1 = createBody("ADMIN", null);
        a1.put("fullName", tag + " Ba");
        send("POST", BASE, adminToken, s1).andExpect(status().isCreated());
        Long s2Id = json(send("POST", BASE, adminToken, s2)).get("id").asLong();
        Long a1Id = json(send("POST", BASE, adminToken, a1)).get("id").asLong();
        User c = users.newUser("ROLE_CUSTOMER", tag + " Khách");

        getAs(adminToken, BASE + "?q=" + tag.toLowerCase())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(a1Id))
                .andExpect(jsonPath("$.items[*].role", everyItem(oneOf("STAFF", "ADMIN"))));
        getAs(adminToken, BASE + "?q=" + tag + "&role=ADMIN").andExpect(jsonPath("$.totalElements").value(1));
        getAs(adminToken, BASE + "?q=" + tag + "&branchId=" + branchB.getId())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(s2Id));
        getAs(adminToken, BASE + "?q=" + tag + "&size=2&page=1").andExpect(jsonPath("$.items", hasSize(1)));
        getAs(adminToken, BASE + "?q=" + tag + "&status=LOCKED").andExpect(jsonPath("$.totalElements").value(0));
        for (String bad : new String[]{"?role=CUSTOMER", "?status=BANNED", "?size=0", "?size=101", "?page=-1"}) {
            getAs(adminToken, BASE + bad).andExpect(status().isBadRequest());
        }
        assertFalse(getAs(adminToken, BASE).andReturn().getResponse().getContentAsString().contains("$2a$"));

        getAs(adminToken, BASE + "/" + s2Id).andExpect(status().isOk()).andExpect(jsonPath("$.branchName").value(branchB.getName()));
        getAs(adminToken, BASE + "/" + c.getId()).andExpect(status().isNotFound());
        getAs(adminToken, BASE + "/99999999").andExpect(status().isNotFound());
    }

    // ===================== Sửa =====================

    @Test
    @DisplayName("Sửa họ tên/SĐT/chuyển chi nhánh → 200 + audit trước/sau; không đổi gì → không audit")
    void updateStaff() throws Exception {
        Long id = json(send("POST", BASE, adminToken, createBody("STAFF", branchA.getId()))).get("id").asLong();
        long before = auditCount();
        String newPhone = randomPhone();

        send("PUT", BASE + "/" + id, adminToken, updateBody("Tên Mới", newPhone, branchB.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Tên Mới"))
                .andExpect(jsonPath("$.phone").value(newPhone))
                .andExpect(jsonPath("$.branchId").value(branchB.getId()));
        assertEquals(before + 1, auditCount());
        JsonNode d = objectMapper.readTree(lastAudit().getDetails());
        assertEquals("STAFF_UPDATED", lastAudit().getAction());
        assertEquals(branchA.getId(), d.get("before").get("branchId").asLong());
        assertEquals(branchB.getId(), d.get("after").get("branchId").asLong());

        send("PUT", BASE + "/" + id, adminToken, updateBody("Tên Mới", newPhone, branchB.getId())).andExpect(status().isOk());
        assertEquals(before + 1, auditCount(), "không đổi gì → không audit");
    }

    @Test
    @DisplayName("Sửa: SĐT trùng → 409; chi nhánh mới INACTIVE → 409; giữ chi nhánh cũ đã INACTIVE → 200; STAFF bỏ chi nhánh → 400; khách → 404")
    void updateRules() throws Exception {
        Long id = json(send("POST", BASE, adminToken, createBody("STAFF", branchA.getId()))).get("id").asLong();
        send("PUT", BASE + "/" + id, adminToken, updateBody("X", "0903456789", branchA.getId())).andExpect(status().isConflict());
        send("PUT", BASE + "/" + id, adminToken, updateBody("X", randomPhone(), branchOff.getId())).andExpect(status().isConflict());
        send("PUT", BASE + "/" + id, adminToken, updateBody("X", randomPhone(), null)).andExpect(status().isBadRequest());

        branchA.setStatus(ActiveStatus.INACTIVE);
        branchRepository.saveAndFlush(branchA);
        send("PUT", BASE + "/" + id, adminToken, updateBody("Giữ chi nhánh", randomPhone(), branchA.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(branchA.getId()));

        User c = users.newUser("ROLE_CUSTOMER", "UpdCust");
        send("PUT", BASE + "/" + c.getId(), adminToken, updateBody("X", randomPhone(), branchB.getId())).andExpect(status().isNotFound());
    }

    // ===================== UC15 liên quan =====================

    @Test
    @DisplayName("UC15: hạ ADMIN → STAFF khi chưa có chi nhánh → 409; gán chi nhánh rồi hạ → 200")
    void demoteAdminNeedsBranch() throws Exception {
        Long id = json(send("POST", BASE, adminToken, createBody("ADMIN", null))).get("id").asLong();
        mockMvc.perform(put("/api/admin/users/" + id + "/role").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"STAFF\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("chi nhánh")));
        User u = userRepository.findById(id).orElseThrow();
        send("PUT", BASE + "/" + id, adminToken, updateBody(u.getFullName(), u.getPhone(), branchA.getId())).andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/users/" + id + "/role").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"STAFF\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));
        getAs(adminToken, BASE + "/" + id).andExpect(jsonPath("$.branchId").value(branchA.getId()));
    }

    // ===================== Phân quyền =====================

    @Test
    @DisplayName("RBAC: STAFF/CUSTOMER → 403; không token → 401")
    void rbac() throws Exception {
        getAs(null, BASE).andExpect(status().isUnauthorized());
        send("POST", BASE, null, createBody("STAFF", branchA.getId())).andExpect(status().isUnauthorized());
        getAs(staffToken, BASE).andExpect(status().isForbidden());
        getAs(customerToken, BASE).andExpect(status().isForbidden());
        send("POST", BASE, staffToken, createBody("STAFF", branchA.getId())).andExpect(status().isForbidden());
        send("PUT", BASE + "/1", customerToken, updateBody("X", randomPhone(), branchA.getId())).andExpect(status().isForbidden());
        mockMvc.perform(delete(BASE + "/1").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());
    }
}
