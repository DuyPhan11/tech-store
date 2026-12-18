package com.techstore.chat;

import com.techstore.chat.dto.ChatRequest;
import com.techstore.chat.dto.ChatResponse;

public interface ChatService {
    ChatResponse chat(ChatRequest request, String clientIp);
}
