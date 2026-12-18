package com.techstore.chat;

import com.techstore.chat.dto.ChatMessageDto;

import java.util.List;
import java.util.Optional;

public interface GeminiClient {
    Optional<String> generateReply(String systemInstruction, List<ChatMessageDto> history, String userMessage);
}
