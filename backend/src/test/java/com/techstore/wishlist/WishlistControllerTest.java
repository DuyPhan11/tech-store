package com.techstore.wishlist;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.checkout.CheckoutCouponSupport;
import com.techstore.order.OrderTestFixtures;
import com.techstore.order.OrderTestFixtures.Scenario;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.repository.ProductRepository;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:uc21wishlist;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER")
@AutoConfigureMockMvc
class WishlistControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderTestFixtures fixtures;
    @Autowired private CheckoutCouponSupport support;
    @Autowired private ProductRepository productRepository;

    private String token;
    private Scenario sc;

    @BeforeEach
    void setUp() throws Exception {
        User customer = support.newCustomer();
        token = login(customer.getEmail(), CheckoutCouponSupport.PASSWORD);
        sc = fixtures.scenario(5);
    }

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    @DisplayName("UC21: thêm, idempotent, xem danh sách/ids, xóa khỏi yêu thích")
    void addListAndRemoveWishlist() throws Exception {
        Long productId = sc.product().getId();

        // Chưa đăng nhập -> 401
        mockMvc.perform(get("/api/wishlist"))
                .andExpect(status().isUnauthorized());

        // Thêm lần 1 -> 201
        mockMvc.perform(post("/api/wishlist/" + productId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(productId))
                .andExpect(jsonPath("$.inStock").value(true));

        // Thêm lại lần 2 -> 200 (idempotent, không nhân đôi)
        mockMvc.perform(post("/api/wishlist/" + productId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId));

        // Lấy danh sách & ids
        mockMvc.perform(get("/api/wishlist")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].productId").value(productId));

        mockMvc.perform(get("/api/wishlist/ids")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItem(productId.intValue())));

        // Xóa -> 204
        mockMvc.perform(delete("/api/wishlist/" + productId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/wishlist")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("UC21: thêm sản phẩm không tồn tại hoặc INACTIVE -> 404")
    void addMissingOrInactiveProductReturns404() throws Exception {
        mockMvc.perform(post("/api/wishlist/9999999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        sc.product().setStatus(ActiveStatus.INACTIVE);
        productRepository.save(sc.product());

        mockMvc.perform(post("/api/wishlist/" + sc.product().getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }
}
