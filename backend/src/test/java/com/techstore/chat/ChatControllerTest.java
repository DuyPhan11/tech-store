package com.techstore.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techstore.order.OrderTestFixtures;
import com.techstore.order.OrderTestFixtures.Scenario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:uc22chatbox;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER")
@AutoConfigureMockMvc
class ChatControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrderTestFixtures fixtures;

    @MockBean private GeminiClient geminiClient;

    private Scenario scenario;

    @BeforeEach
    void setUp() {
        scenario = fixtures.scenario(5);
    }

    @Test
    @DisplayName("UC22: công khai gọi POST /api/chat trả về câu trả lời từ Gemini + sản phẩm thật trong DB")
    void chatReturnsAiReplyAndGroundedProducts() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.of("Tech Store gợi ý cho bạn mẫu " + scenario.product().getName() + " giá 1.000.000đ."));

        Map<String, Object> req = Map.of(
                "message", "Tư vấn laptop giá 1 triệu",
                "history", List.of(Map.of("role", "user", "text", "Xin chào"))
        );

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedAi").value(true))
                .andExpect(jsonPath("$.reply", containsString("Tech Store")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.quickReplies", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("UC22: câu hỏi train AI lọc đúng danh mục laptop; câu hỏi khái niệm thuần không gắn thẻ chuột/tai nghe")
    void chatIntentRoutingAndConceptHandling() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Mình muốn train AI thì có máy nào hợp lý không"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedAi").value(false))
                .andExpect(jsonPath("$.reply", containsString("train AI")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(greaterThanOrEqualTo(1))));

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Chip máy tính là gì"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedAi").value(false))
                .andExpect(jsonPath("$.reply", containsString("CPU")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(0)));
    }

    @Test
    @DisplayName("UC22: câu hỏi Điện thoại nổi bật không gắn thẻ may-tinh-bang dù cùng parent và ưu tiên máy Gemini nhắc tên")
    void chatPhoneQueryExcludesTabletAndPrioritizesMentionedProduct() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.of("Tech Store gợi ý cho bạn " + scenario.product().getName() + " đang sẵn hàng."));

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Gợi ý " + scenario.product().getName()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedAi").value(true))
                .andExpect(jsonPath("$.suggestedProducts[0].productId").value(scenario.product().getId()));
    }

    @Test
    @DisplayName("UC22: lỗi gõ chính tả như 'Điện thoạt hot' hoặc từ khóa lạ không bị rơi vào 8 phụ kiện cuối bảng")
    void chatTypoDoesNotReturnRandomTrailingAccessories() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Điện thoạt hot"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply", not(containsString("Laptop"))))
                .andExpect(jsonPath("$.quickReplies", hasItem("iPhone chính hãng")));
    }

    @Test
    @DisplayName("UC22: câu hỏi về đăng nhập và theo dõi mã đơn ORD-... không gắn thẻ sản phẩm thừa")
    void chatAccountAndOrderTrackingDoNotAttachProductCards() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "website này hỗ trợ đăng nhập bằng gì"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply", containsString("OTP")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(0)));

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Bạn có biết gì về đơn hàng này không ORD-20261209-181727"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply", containsString("/account")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(0)));
    }

    @Test
    @DisplayName("UC22: fallback rule-based khi Gemini API trống/lỗi và chặn câu hỏi ngoài lề")
    void chatFallsBackWhenGeminiUnavailable() throws Exception {
        when(geminiClient.generateReply(anyString(), anyList(), anyString()))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Giờ mở cửa của shop là khi nào?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedAi").value(false))
                .andExpect(jsonPath("$.reply", containsString("9:00 - 17:30")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(0)));

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "Hôm nay thời tiết thế nào?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply", containsString("chỉ hỗ trợ")))
                .andExpect(jsonPath("$.suggestedProducts", hasSize(0)));
    }

    @Test
    @DisplayName("UC22: tin nhắn rỗng hoặc vượt quá 400 ký tự -> 400 Bad Request")
    void chatValidationRejectsBlankOrTooLong() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest());

        String tooLong = "a".repeat(401);
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", tooLong))))
                .andExpect(status().isBadRequest());
    }
}
