package com.techstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.momo.MomoGatewayClient;
import com.techstore.checkout.momo.MomoUtil;
import com.techstore.order.OrderTestFixtures;
import com.techstore.order.OrderTestFixtures.Scenario;
import com.techstore.order.entity.Order;
import com.techstore.order.entity.PaymentMethod;
import com.techstore.order.entity.PaymentStatus;
import com.techstore.order.repository.OrderRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:uc07momo;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER",
        "app.momo.partner-code=MOMO",
        "app.momo.access-key=TEST_ACCESS_KEY",
        "app.momo.secret-key=TEST_SECRET_KEY_FOR_MOMO_UNIT_TESTS_ONLY"
})
@AutoConfigureMockMvc
class MomoControllerTest {

    private static final String TEST_ACCESS_KEY = "TEST_ACCESS_KEY";
    private static final String TEST_SECRET_KEY = "TEST_SECRET_KEY_FOR_MOMO_UNIT_TESTS_ONLY";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderTestFixtures fixtures;
    @Autowired private CheckoutCouponSupport support;
    @Autowired private OrderRepository orderRepository;
    @Autowired private InventoryRepository inventoryRepository;

    @MockBean private MomoGatewayClient momoGatewayClient;

    private Scenario scenario;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        User customer = support.newCustomer();
        token = login(customer.getEmail(), CheckoutCouponSupport.PASSWORD);
        scenario = fixtures.scenario(10);

        when(momoGatewayClient.createTransaction(anyString(), anyMap())).thenAnswer(inv -> {
            Map<?, ?> payload = inv.getArgument(1);
            String orderId = String.valueOf(payload.get("orderId"));
            return objectMapper.createObjectNode()
                    .put("resultCode", 0)
                    .put("payUrl", "https://test-payment.momo.vn/v2/gateway/pay?t=" + orderId)
                    .put("message", "Thành công.");
        });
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
    @DisplayName("MoMo: create trả payUrl chưa trừ kho; confirm chữ ký hợp lệ tạo Order PAID & trừ kho (idempotent); hủy đơn -> REFUNDED")
    void createAndConfirmAndCancelMomoOrder() throws Exception {
        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(scenario.product().getId());
        req.setQuantity(2);
        req.setBranchId(scenario.branch().getId());
        req.setPaymentMethod("MOMO");
        req.setRecipientName("Nguyen Van A");
        req.setRecipientPhone("0901234567");
        req.setShippingAddress("123 Le Loi, Q1");

        MvcResult createResult = mockMvc.perform(post("/api/payments/momo/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payUrl").isString())
                .andExpect(jsonPath("$.orderId").isString())
                .andReturn();

        JsonNode createNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String momoOrderId = createNode.get("orderId").asText();
        String requestId = createNode.get("requestId").asText();
        long amountVnd = createNode.get("amountVnd").asLong();
        assertTrue(createNode.get("payUrl").asText().contains("test-payment.momo.vn"));

        // Chưa trừ tồn kho ở bước create
        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        Map<String, String> momoParams = buildSignedReturnParams(momoOrderId, requestId, amountVnd, "0", "402000123");

        MvcResult confirmResult = mockMvc.perform(post("/api/payments/momo/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(momoParams)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("MOMO"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andReturn();

        JsonNode confirmNode = objectMapper.readTree(confirmResult.getResponse().getContentAsString());
        long orderId = confirmNode.get("orderId").asLong();

        // Đã trừ tồn kho sau khi confirm thành công
        assertEquals(8, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        // Idempotent confirm lần 2 không trừ kho lần 2
        mockMvc.perform(post("/api/payments/momo/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(momoParams)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId));
        assertEquals(8, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        // Hủy đơn MoMo đã thanh toán -> REFUNDED + hoàn kho
        mockMvc.perform(post("/api/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"Đổi ý\"}"))
                .andExpect(status().isOk());

        Order cancelled = orderRepository.findById(orderId).orElseThrow();
        assertEquals(PaymentMethod.MOMO, cancelled.getPaymentMethod());
        assertEquals(PaymentStatus.REFUNDED, cancelled.getPaymentStatus());
        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());
    }

    @Test
    @DisplayName("MoMo: hủy thanh toán (resultCode=1006) hoặc sai chữ ký -> 400 và không tạo đơn / không trừ kho")
    void cancelledOrTamperedMomoFailsWithoutOrder() throws Exception {
        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(scenario.product().getId());
        req.setQuantity(1);
        req.setBranchId(scenario.branch().getId());
        req.setPaymentMethod("MOMO");
        req.setRecipientName("Nguyen Van A");
        req.setRecipientPhone("0901234567");
        req.setShippingAddress("123 Le Loi, Q1");

        MvcResult createResult = mockMvc.perform(post("/api/payments/momo/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode createNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String momoOrderId = createNode.get("orderId").asText();
        String requestId = createNode.get("requestId").asText();
        long amountVnd = createNode.get("amountVnd").asLong();

        Map<String, String> tampered = buildSignedReturnParams(momoOrderId, requestId, amountVnd, "0", "402000124");
        tampered.put("signature", "deadbeef");
        mockMvc.perform(post("/api/payments/momo/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tampered)))
                .andExpect(status().isBadRequest());

        Map<String, String> cancelled = buildSignedReturnParams(momoOrderId, requestId, amountVnd, "1006", "402000125");
        mockMvc.perform(post("/api/payments/momo/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cancelled)))
                .andExpect(status().isBadRequest());

        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());
    }

    private Map<String, String> buildSignedReturnParams(
            String orderId,
            String requestId,
            long amountVnd,
            String resultCode,
            String transId
    ) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("partnerCode", "MOMO");
        params.put("orderId", orderId);
        params.put("requestId", requestId);
        params.put("amount", String.valueOf(amountVnd));
        params.put("orderInfo", "Thanh toan don hang Tech Store " + orderId);
        params.put("orderType", "momo_wallet");
        params.put("transId", transId);
        params.put("resultCode", resultCode);
        params.put("message", "0".equals(resultCode) ? "Thành công." : "Giao dịch bị từ chối bởi người dùng.");
        params.put("payType", "qr");
        params.put("responseTime", "1733728000000");
        params.put("extraData", "");

        String raw = MomoUtil.buildRedirectRawSignature(TEST_ACCESS_KEY, params);
        params.put("signature", MomoUtil.hmacSha256(TEST_SECRET_KEY, raw));
        return params;
    }
}
