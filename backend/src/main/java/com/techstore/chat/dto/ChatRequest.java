package com.techstore.chat.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ChatRequest(
        @NotBlank(message = "Vui lòng nhập nội dung câu hỏi")
        @Size(max = 400, message = "Tin nhắn tối đa 400 ký tự")
        String message,

        @Size(max = 12, message = "Lịch sử tối đa 12 tin nhắn")
        @Valid
        List<ChatMessageDto> history
) {
}
