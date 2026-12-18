package com.techstore.chat.dto;

import jakarta.validation.constraints.Size;

public record ChatMessageDto(
        String role,
        @Size(max = 1000) String text
) {
}
