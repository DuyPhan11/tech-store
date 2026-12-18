import { apiFetch } from './apiClient'
import type { ChatHistoryItem, ChatResponse } from '../../features/chat/chatTypes'

export const chatApi = {
  sendMessage(message: string, history: ChatHistoryItem[]): Promise<ChatResponse> {
    return apiFetch<ChatResponse>('/chat', {
      method: 'POST',
      body: JSON.stringify({ message, history }),
    })
  },
}
