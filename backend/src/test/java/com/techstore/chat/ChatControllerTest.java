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
                .andExpect(jsonPath("$.suggestedProducts", hasSize(greaterThanOrEqualTo(1))));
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
