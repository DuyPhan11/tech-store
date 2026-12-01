package com.techstore.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.auth.dto.LoginResponse;
import com.techstore.common.audit.AuditLog;
import com.techstore.common.audit.AuditLogRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.repository.BranchRepository;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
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
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC16 — Quản lý chi nhánh: đặt/gỡ người quản lý, tự gỡ khi chuyển chi nhánh / bị khóa (ADR-029). */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BranchManagerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private UserTestSupport users;

    private String adminToken;
    private String staffToken;
    private Branch branchA;
    private Branch branchB;
    private User staffA;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin@techstore.vn", "Admin@123");
        staffToken = login("staff@techstore.vn", "Staff@123");
        String s = UUID.randomUUID().toString().substring(0, 6);
        branchA = branchRepository.save(new Branch("QL A " + s, null, "1 A, TP.HCM", ActiveStatus.ACTIVE));
        branchB = branchRepository.save(new Branch("QL B " + s, null, "2 B, Hà Nội", ActiveStatus.ACTIVE));
        staffA = users.newUser("ROLE_STAFF", "Quản lý A");
        staffA.setBranchId(branchA.getId());
        userRepository.saveAndFlush(staffA);
    }

    private String login(String identifier, String password) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readValue(r.getResponse().getContentAsString(), LoginResponse.class).getAccessToken();
    }

    private ResultActions setManager(String token, Long branchId, Long managerId) throws Exception {
        return mockMvc.perform(put("/api/admin/branches/" + branchId + "/manager")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"managerId\":" + managerId + "}"));
    }

    private Long managerOf(Branch b) {
        return branchRepository.findById(b.getId()).orElseThrow().getManagerId();
    }

    private long branchAudits() {
        return auditLogRepository.countByEntityName("branches");
    }

    @Test
    @DisplayName("Đặt quản lý hợp lệ → 200 + managerName; danh sách chi nhánh & nhân viên phản ánh; audit BRANCH_MANAGER_CHANGED; gỡ → null")
    void setAndClearManager() throws Exception {
        long before = branchAudits();
        setManager(adminToken, branchA.getId(), staffA.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(staffA.getId()))
                .andExpect(jsonPath("$.managerName").value(staffA.getFullName()));
        assertEquals(before + 1, branchAudits());
        List<AuditLog> logs = auditLogRepository.findByEntityNameOrderByIdAsc("branches");
        AuditLog log = logs.get(logs.size() - 1);
        assertEquals("BRANCH_MANAGER_CHANGED", log.getAction());
        assertEquals(branchA.getId(), log.getEntityId());
        assertEquals(staffA.getId(), objectMapper.readTree(log.getDetails()).get("toManagerId").asLong());

        MvcResult list = mockMvc.perform(get("/api/admin/branches").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode arr = objectMapper.readTree(list.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        boolean found = false;
        for (JsonNode n : arr) {
            if (n.get("id").asLong() == branchA.getId()) {
                assertEquals(staffA.getFullName(), n.get("managerName").asText());
                found = true;
            }
        }
        assertTrue(found);
        mockMvc.perform(get("/api/admin/staff/" + staffA.getId()).header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.isBranchManager").value(true));

        setManager(adminToken, branchA.getId(), staffA.getId()).andExpect(status().isOk()); // giống hiện tại
        assertEquals(before + 1, branchAudits());

        setManager(adminToken, branchA.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(nullValue()))
                .andExpect(jsonPath("$.managerName").value(nullValue()));
        assertNull(managerOf(branchA));
        assertEquals(before + 2, branchAudits());
    }

    @Test
    @DisplayName("Đặt quản lý không hợp lệ: khác chi nhánh / khách / bị khóa → 409; không tồn tại → 404; không audit")
    void invalidManager() throws Exception {
        long before = branchAudits();
        setManager(adminToken, branchB.getId(), staffA.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("không thuộc chi nhánh")));
        User customer = users.newUser("ROLE_CUSTOMER", "KhachQL");
        setManager(adminToken, branchA.getId(), customer.getId()).andExpect(status().isConflict());
        User locked = users.newUser("ROLE_STAFF", "KhoaQL");
        locked.setBranchId(branchA.getId());
        locked.setStatus(UserStatus.LOCKED);
        userRepository.saveAndFlush(locked);
        setManager(adminToken, branchA.getId(), locked.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("bị khóa")));
        setManager(adminToken, branchA.getId(), 99999999L).andExpect(status().isNotFound());
        setManager(adminToken, 99999999L, staffA.getId()).andExpect(status().isNotFound());
        assertNull(managerOf(branchA));
        assertEquals(before, branchAudits());
    }

    @Test
    @DisplayName("Quản lý chuyển sang chi nhánh khác → manager_id chi nhánh cũ = null (cùng transaction), ghi trong audit STAFF_UPDATED")
    void transferClearsManager() throws Exception {
        setManager(adminToken, branchA.getId(), staffA.getId()).andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/staff/" + staffA.getId()).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"" + staffA.getFullName() + "\",\"phone\":\"" + staffA.getPhone()
                                + "\",\"branchId\":" + branchB.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isBranchManager").value(false));
        assertNull(managerOf(branchA));
        List<AuditLog> logs = auditLogRepository.findByEntityNameOrderByIdAsc("users");
        JsonNode d = objectMapper.readTree(logs.get(logs.size() - 1).getDetails());
        assertEquals(branchA.getId(), d.get("clearedManagerOfBranchIds").get(0).asLong());
    }

    @Test
    @DisplayName("Khóa người đang là quản lý (UC15) → manager_id = null; mở khóa không tự gán lại")
    void lockClearsManager() throws Exception {
        setManager(adminToken, branchA.getId(), staffA.getId()).andExpect(status().isOk());
        mockMvc.perform(patch("/api/admin/users/" + staffA.getId() + "/status").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LOCKED\"}"))
                .andExpect(status().isOk());
        assertNull(managerOf(branchA));
        mockMvc.perform(patch("/api/admin/users/" + staffA.getId() + "/status").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        assertNull(managerOf(branchA));
    }

    @Test
    @DisplayName("STAFF gọi đặt quản lý → 403")
    void rbac() throws Exception {
        setManager(staffToken, branchA.getId(), staffA.getId()).andExpect(status().isForbidden());
        assertNull(managerOf(branchA));
    }
}
