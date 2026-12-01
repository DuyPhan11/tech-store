package com.techstore.dashboard;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.auth.dto.LoginResponse;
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

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC17 — Dashboard: validation tham số và phân quyền qua HTTP (ADR-030). Chỉ đọc. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminDashboardControllerTest {

    private static final String URL = "/api/admin/dashboard";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private String adminToken;
    private String staffToken;
    private String customerToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin@techstore.vn", "Admin@123");
        staffToken = login("staff@techstore.vn", "Staff@123");
        customerToken = login("customer@techstore.vn", "Customer@123");
    }

    private String login(String identifier, String password) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readValue(r.getResponse().getContentAsString(), LoginResponse.class).getAccessToken();
    }

    private ResultActions getAs(String token, String url) throws Exception {
        var b = get(url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mockMvc.perform(b);
    }

    @Test
    @DisplayName("STAFF và ADMIN xem được; mặc định 7 ngày; đủ các khối dữ liệu")
    void staffAndAdminCanView() throws Exception {
        getAs(staffToken, URL)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7))
                .andExpect(jsonPath("$.revenueByDay", hasSize(7)))
                .andExpect(jsonPath("$.summary.revenue", notNullValue()))
                .andExpect(jsonPath("$.summary.lowStockCount", notNullValue()))
                .andExpect(jsonPath("$.revenueByBranch").isArray())
                .andExpect(jsonPath("$.topProducts").isArray())
                .andExpect(jsonPath("$.lowStock").isArray());
        getAs(adminToken, URL + "?days=30").andExpect(status().isOk()).andExpect(jsonPath("$.revenueByDay", hasSize(30)));
        getAs(adminToken, URL + "?days=90&branchId=1").andExpect(status().isOk())
                .andExpect(jsonPath("$.revenueByDay", hasSize(90)))
                .andExpect(jsonPath("$.branchId").value(1));
    }

    @Test
    @DisplayName("days không hợp lệ → 400; branchId không tồn tại → 404")
    void invalidParams() throws Exception {
        for (String bad : new String[]{"?days=5", "?days=0", "?days=365", "?days=abc", "?branchId=xyz"}) {
            getAs(adminToken, URL + bad).andExpect(status().isBadRequest());
        }
        getAs(adminToken, URL + "?branchId=99999999").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CUSTOMER → 403; không token → 401")
    void rbac() throws Exception {
        getAs(customerToken, URL).andExpect(status().isForbidden());
        getAs(null, URL).andExpect(status().isUnauthorized());
    }
}
