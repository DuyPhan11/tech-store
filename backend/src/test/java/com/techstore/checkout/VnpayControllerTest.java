package com.techstore.checkout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.auth.dto.LoginRequest;
import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.vnpay.VnpayUtil;
import com.techstore.coupon.CouponTestSupport;
import com.techstore.coupon.entity.DiscountType;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:uc07vnpay;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER",
        "app.vnpay.tmn-code=TESTTMN01",
        "app.vnpay.hash-secret=TEST_SECRET_FOR_VNPAY_UNIT_TESTS_ONLY_123456"
})
@AutoConfigureMockMvc
class VnpayControllerTest {

    private static final String TEST_SECRET = "TEST_SECRET_FOR_VNPAY_UNIT_TESTS_ONLY_123456";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderTestFixtures fixtures;
    @Autowired private CheckoutCouponSupport support;
    @Autowired private CouponTestSupport couponSupport;
    @Autowired private OrderRepository orderRepository;
    @Autowired private InventoryRepository inventoryRepository;

    private Scenario scenario;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        User customer = support.newCustomer();
        token = login(customer.getEmail(), CheckoutCouponSupport.PASSWORD);
        scenario = fixtures.scenario(10);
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
    @DisplayName("VNPay: create trả paymentUrl chưa trừ kho; confirm chữ ký hợp lệ tạo Order PAID & trừ kho (idempotent); hủy đơn -> REFUNDED")
    void createAndConfirmAndCancelVnpayOrder() throws Exception {
        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(scenario.product().getId());
        req.setQuantity(2);
        req.setBranchId(scenario.branch().getId());
        req.setPaymentMethod("VNPAY");
        req.setRecipientName("Nguyen Van A");
        req.setRecipientPhone("0901234567");
        req.setShippingAddress("123 Le Loi, Q1");

        MvcResult createResult = mockMvc.perform(post("/api/payments/vnpay/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentUrl").isString())
                .andExpect(jsonPath("$.txnRef").isString())
                .andReturn();

        JsonNode createNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String txnRef = createNode.get("txnRef").asText();
        long amountVnd = createNode.get("amountVnd").asLong();
        assertTrue(createNode.get("paymentUrl").asText().contains("vnp_SecureHash="));

        // Chưa trừ tồn kho ở bước create
        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        Map<String, String> vnpParams = buildSignedReturnParams(txnRef, amountVnd, "00", "00", "14550001");

        MvcResult confirmResult = mockMvc.perform(post("/api/payments/vnpay/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(vnpParams)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("VNPAY"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andReturn();

        JsonNode confirmNode = objectMapper.readTree(confirmResult.getResponse().getContentAsString());
        long orderId = confirmNode.get("orderId").asLong();

        // Đã trừ tồn kho sau khi confirm thành công
        assertEquals(8, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        // Idempotent confirm lần 2 không trừ kho lần 2
        mockMvc.perform(post("/api/payments/vnpay/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(vnpParams)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId));
        assertEquals(8, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());

        // Hủy đơn VNPay đã thanh toán -> REFUNDED + hoàn kho
        mockMvc.perform(post("/api/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"Đổi ý\"}"))
                .andExpect(status().isOk());

        Order cancelled = orderRepository.findById(orderId).orElseThrow();
        assertEquals(PaymentMethod.VNPAY, cancelled.getPaymentMethod());
        assertEquals(PaymentStatus.REFUNDED, cancelled.getPaymentStatus());
        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());
    }

    @Test
    @DisplayName("VNPay: hủy thanh toán (code=24) hoặc sai chữ ký -> 400 và không tạo đơn / không trừ kho")
    void cancelledOrTamperedVnpayFailsWithoutOrder() throws Exception {
        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(scenario.product().getId());
        req.setQuantity(1);
        req.setBranchId(scenario.branch().getId());
        req.setPaymentMethod("VNPAY");
        req.setRecipientName("Nguyen Van A");
        req.setRecipientPhone("0901234567");
        req.setShippingAddress("123 Le Loi, Q1");

        MvcResult createResult = mockMvc.perform(post("/api/payments/vnpay/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode createNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String txnRef = createNode.get("txnRef").asText();
        long amountVnd = createNode.get("amountVnd").asLong();

        Map<String, String> tampered = buildSignedReturnParams(txnRef, amountVnd, "00", "00", "14550002");
        tampered.put("vnp_SecureHash", "deadbeef");
        mockMvc.perform(post("/api/payments/vnpay/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tampered)))
                .andExpect(status().isBadRequest());

        Map<String, String> cancelled = buildSignedReturnParams(txnRef, amountVnd, "24", "02", "14550003");
        mockMvc.perform(post("/api/payments/vnpay/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cancelled)))
                .andExpect(status().isBadRequest());

        assertEquals(10, inventoryRepository.findByProductIdAndBranchId(scenario.product().getId(), scenario.branch().getId()).orElseThrow().getQuantity());
    }

    @Test
    @DisplayName("VNPay: create và confirm có áp dụng mã giảm giá tính đúng finalAmount và tạo đơn hợp lệ")
    void createAndConfirmVnpayWithCouponAppliesDiscountCleanly() throws Exception {
        String code = CouponTestSupport.uniqueCode("VNP");
        couponSupport.activeCoupon(code, DiscountType.FIXED_AMOUNT, "200000", "500000", null);

        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(scenario.product().getId());
        req.setQuantity(2);
        req.setBranchId(scenario.branch().getId());
        req.setPaymentMethod("VNPAY");
        req.setCouponCode(code);
        req.setRecipientName("Nguyen Van A");
        req.setRecipientPhone("0901234567");
        req.setShippingAddress("123 Le Loi, Q1");

        MvcResult createResult = mockMvc.perform(post("/api/payments/vnpay/create")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountVnd").value(1800000))
                .andReturn();

        JsonNode createNode = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String txnRef = createNode.get("txnRef").asText();
        Map<String, String> vnpParams = buildSignedReturnParams(txnRef, 1800000, "00", "00", "14550099");

        mockMvc.perform(post("/api/payments/vnpay/confirm")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(vnpParams)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discountAmount").value(200000))
                .andExpect(jsonPath("$.finalAmount").value(1800000));
    }

    private Map<String, String> buildSignedReturnParams(String txnRef, long amountVnd, String responseCode, String txStatus, String txNo) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_TmnCode", "TESTTMN01");
        params.put("vnp_Amount", String.valueOf(amountVnd * 100L));
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_OrderInfo", "Thanh toan don hang Tech Store " + txnRef);
        params.put("vnp_ResponseCode", responseCode);
        params.put("vnp_TransactionStatus", txStatus);
        params.put("vnp_TransactionNo", txNo);
        params.put("vnp_TxnRef", txnRef);

        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder hashData = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (!hashData.isEmpty()) hashData.append('&');
            hashData.append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), StandardCharsets.US_ASCII));
        }
        params.put("vnp_SecureHash", VnpayUtil.hmacSha512(TEST_SECRET, hashData.toString()));
        return params;
    }
}
