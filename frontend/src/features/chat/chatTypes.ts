export interface ChatHistoryItem {
  role: 'user' | 'model'
  text: string
}

export interface ChatProductSuggestion {
  productId: number
  name: string
  slug: string
  brandName: string | null
  priceVnd: number
  imageUrl: string | null
  inStock: boolean
}

export interface ChatResponse {
  reply: string
  suggestedProducts: ChatProductSuggestion[]
  usedAi: boolean
  quickReplies?: string[]
}

export interface ChatUiMessage {
  id: string
  role: 'user' | 'model'
  text: string
  suggestedProducts?: ChatProductSuggestion[]
  usedAi?: boolean
  quickReplies?: string[]
}
