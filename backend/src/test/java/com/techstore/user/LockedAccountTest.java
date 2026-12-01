package com.techstore.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.auth.dto.LoginResponse;
import com.techstore.user.entity.User;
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

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ADR-028 / BUSINESS_RULES §1 — tài khoản LOCKED không dùng được API bảo vệ dù còn token cũ;
 * API public vẫn dùng được; mở khóa thì token cũ dùng lại được.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LockedAccountTest {

    private static final String LOCKED_MSG = "Tài khoản của bạn đã bị khóa";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserTestSupport users;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        adminToken = login("admin@techstore.vn", "Admin@123").andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        adminToken = objectMapper.readValue(adminToken, LoginResponse.class).getAccessToken();
    }

    private ResultActions login(String identifier, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(identifier, password))));
    }

    private String token(User u) throws Exception {
        MvcResult r = login(u.getEmail(), UserTestSupport.PASSWORD).andExpect(status().isOk()).andReturn();
        return objectMapper.readValue(r.getResponse().getContentAsString(), LoginResponse.class).getAccessToken();
    }

    private ResultActions getAs(String token, String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + token));
    }

    private void setStatus(Long id, String value) throws Exception {
        mockMvc.perform(patch("/api/admin/users/" + id + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + value + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Khách bị khóa dùng token cũ: /api/cart, /api/me → 403 kèm thông báo khóa; API public vẫn 200; đăng nhập lại 403; mở khóa dùng lại được")
    void lockedCustomerWithOldToken() throws Exception {
        User c = users.newUser("ROLE_CUSTOMER", "Locked");
        String token = token(c);
        getAs(token, "/api/cart").andExpect(status().isOk());

        setStatus(c.getId(), "LOCKED");

        getAs(token, "/api/cart")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message", containsString(LOCKED_MSG)))
                .andExpect(jsonPath("$.path").value("/api/cart"));
        getAs(token, "/api/me")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString(LOCKED_MSG)));
        mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"productId\":1,\"quantity\":1}"))
                .andExpect(status().isForbidden());
        getAs(token, "/api/admin/users")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString(LOCKED_MSG)));

        // API public vẫn dùng được (frontend gửi kèm token mọi request)
        getAs(token, "/api/products").andExpect(status().isOk());
        getAs(token, "/api/categories").andExpect(status().isOk());

        login(c.getEmail(), UserTestSupport.PASSWORD).andExpect(status().isForbidden());

        setStatus(c.getId(), "ACTIVE");
        getAs(token, "/api/cart").andExpect(status().isOk());
        getAs(token, "/api/me").andExpect(status().isOk());
    }

    @Test
    @DisplayName("Nhân viên / admin bị khóa dùng token cũ gọi /api/admin/** → 403 kèm thông báo khóa")
    void lockedStaffAndAdminWithOldToken() throws Exception {
        User s = users.newUser("ROLE_STAFF", "LockedStaff");
        User a = users.newUser("ROLE_ADMIN", "LockedAdmin");
        String staffToken = token(s);
        String otherAdminToken = token(a);
        getAs(staffToken, "/api/admin/coupons").andExpect(status().isOk());
        getAs(otherAdminToken, "/api/admin/users").andExpect(status().isOk());

        setStatus(s.getId(), "LOCKED");
        setStatus(a.getId(), "LOCKED");

        getAs(staffToken, "/api/admin/coupons")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString(LOCKED_MSG)));
        getAs(otherAdminToken, "/api/admin/users")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString(LOCKED_MSG)));
        mockMvc.perform(patch("/api/admin/users/" + s.getId() + "/status")
                        .header("Authorization", "Bearer " + otherAdminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Không token vẫn 401 như cũ (không bị nhầm thành 403)")
    void noTokenStill401() throws Exception {
        mockMvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }
}
