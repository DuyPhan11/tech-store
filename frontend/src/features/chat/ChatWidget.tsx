import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { chatApi } from '../../lib/api/chatApi'
import type { ChatHistoryItem, ChatUiMessage } from './chatTypes'
import styles from './ChatWidget.module.css'

const STORAGE_KEY = 'techstore_chat_history_v1'
const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })

const WELCOME_MESSAGE: ChatUiMessage = {
  id: 'welcome',
  role: 'model',
  text: 'Xin chào! Mình là trợ lý Tech Store. Bạn cần tư vấn sản phẩm (laptop, điện thoại, màn hình, phụ kiện) hoặc hỏi về giao hàng, thanh toán, khuyến mãi?',
}

const DEFAULT_QUICK_PROMPTS = [
  'Laptop dưới 25 triệu',
  'Tai nghe hoặc chuột gaming',
  'Chính sách giao hàng',
  'Hỗ trợ thanh toán gì?',
]

function loadStoredMessages(): ChatUiMessage[] {
  if (typeof window === 'undefined') return [WELCOME_MESSAGE]
  try {
    const raw = window.sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return [WELCOME_MESSAGE]
    const parsed = JSON.parse(raw) as ChatUiMessage[]
    return Array.isArray(parsed) && parsed.length > 0 ? parsed : [WELCOME_MESSAGE]
  } catch {
    return [WELCOME_MESSAGE]
  }
}

export function ChatWidget() {
  const navigate = useNavigate()
  const [isOpen, setIsOpen] = useState(false)
  const [messages, setMessages] = useState<ChatUiMessage[]>(loadStoredMessages)
  const [input, setInput] = useState('')
  const [isSending, setIsSending] = useState(false)
  const listRef = useRef<HTMLDivElement | null>(null)

  useEffect(() => {
    if (typeof window === 'undefined') return
    try {
      window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(messages.slice(-20)))
    } catch {
      // Ignore storage quota errors
    }
  }, [messages])

  useEffect(() => {
    if (isOpen && listRef.current) {
      listRef.current.scrollTop = listRef.current.scrollHeight
    }
  }, [isOpen, messages, isSending])

  const lastRatedBotMsg = [...messages]
    .reverse()
    .find(m => m.role === 'model' && typeof m.usedAi === 'boolean')

  const activeQuickPrompts =
    lastRatedBotMsg?.quickReplies && lastRatedBotMsg.quickReplies.length > 0
      ? lastRatedBotMsg.quickReplies
      : DEFAULT_QUICK_PROMPTS

  const sendQuestion = async (rawText: string) => {
    const text = rawText.trim()
    if (!text || isSending) return

    const userMsg: ChatUiMessage = {
      id: `u-${Date.now()}`,
      role: 'user',
      text,
    }

    const historyPayload: ChatHistoryItem[] = messages
      .filter(m => m.id !== 'welcome')
      .slice(-6)
      .map(m => ({ role: m.role, text: m.text }))

    setMessages(prev => [...prev, userMsg])
    setInput('')
    setIsSending(true)

    try {
      const res = await chatApi.sendMessage(text, historyPayload)
      const botMsg: ChatUiMessage = {
        id: `m-${Date.now()}`,
        role: 'model',
        text: res.reply,
        suggestedProducts: res.suggestedProducts,
        usedAi: res.usedAi,
        quickReplies: res.quickReplies,
      }
      setMessages(prev => [...prev, botMsg])
    } catch (err: unknown) {
      const errText = (err as Error)?.message || 'Hiện không thể kết nối trợ lý. Bạn vui lòng thử lại sau ít phút.'
      setMessages(prev => [
        ...prev,
        {
          id: `e-${Date.now()}`,
          role: 'model',
          text: errText,
          usedAi: false,
        },
      ])
    } finally {
      setIsSending(false)
    }
  }

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault()
    void sendQuestion(input)
  }

  const handleClear = () => {
    setMessages([WELCOME_MESSAGE])
    if (typeof window !== 'undefined') {
      window.sessionStorage.removeItem(STORAGE_KEY)
    }
  }

  return (
    <div className={styles.chatRoot}>
      {!isOpen ? (
        <button
          type="button"
          className={styles.launcherBtn}
          onClick={() => setIsOpen(true)}
          aria-label="Mở trợ lý tư vấn Tech Store"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
            <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
          </svg>
          <span>Tư vấn Tech Store</span>
        </button>
      ) : (
        <section className={styles.panel} aria-label="Trợ lý tư vấn Tech Store">
          <header className={styles.header}>
            <div className={styles.headerBrand}>
              <span className={styles.headerBadge} aria-hidden="true">
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#ffffff" strokeWidth="2.2">
                  <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
                </svg>
              </span>
              <div>
                <h2 className={styles.headerTitle}>Trợ lý Tech Store</h2>
                <div className={styles.headerStatus}>
                  <span
                    className={
                      lastRatedBotMsg?.usedAi === false ? styles.fallbackDot : styles.onlineDot
                    }
                  />
                  <span>
                    {lastRatedBotMsg
                      ? lastRatedBotMsg.usedAi
                        ? 'Đang trả lời bởi Gemini AI'
                        : 'Đang dùng chế độ Hệ thống tự động'
                      : 'Gợi ý sản phẩm & giải đáp cửa hàng'}
                  </span>
                </div>
              </div>
            </div>

            <div className={styles.headerActions}>
              <button
                type="button"
                className={styles.iconBtn}
                onClick={handleClear}
                title="Làm mới cuộc trò chuyện"
              >
                Làm mới
              </button>
              <button
                type="button"
                className={styles.iconBtn}
                onClick={() => setIsOpen(false)}
                aria-label="Đóng hộp thoại tư vấn"
              >
                ✕
              </button>
            </div>
          </header>

          <div ref={listRef} className={styles.messages}>
            {messages.map(msg =>
              msg.role === 'user' ? (
                <div key={msg.id} className={styles.msgRowUser}>
                  <div className={styles.bubbleUser}>{msg.text}</div>
                </div>
              ) : (
                <div key={msg.id} className={styles.msgRowBot}>
                  <div className={styles.bubbleBot}>{msg.text}</div>
                  {typeof msg.usedAi === 'boolean' && (
                    <span
                      className={msg.usedAi ? styles.sourceBadgeAi : styles.sourceBadgeSystem}
                      title={
                        msg.usedAi
                          ? 'Phản hồi được tạo bởi Google Gemini AI từ dữ liệu Tech Store'
                          : 'Phản hồi tự động từ quy tắc hệ thống Tech Store (chưa dùng Gemini AI)'
                      }
                    >
                      {msg.usedAi ? '✨ Gemini AI' : '⚙ Hệ thống tự động'}
                    </span>
                  )}
                  {msg.suggestedProducts && msg.suggestedProducts.length > 0 && (
                    <div className={styles.productList}>
                      {msg.suggestedProducts.map(prod => (
                        <a
                          key={prod.productId}
                          href={`/products/${prod.slug}`}
                          className={styles.productCard}
                          onClick={e => {
                            e.preventDefault()
                            navigate(`/products/${prod.slug}`)
                          }}
                        >
                          <img
                            src={prod.imageUrl || 'https://images.unsplash.com/photo-1587831990711-23ca6441447b?w=200&auto=format&fit=crop&q=60'}
                            alt={prod.name}
                            className={styles.productThumb}
                          />
                          <div className={styles.productMeta}>
                            <div className={styles.productName}>{prod.name}</div>
                            <div className={styles.productBottom}>
                              <span className={styles.productPrice}>{currency.format(prod.priceVnd)}</span>
                              <span className={prod.inStock ? styles.stockIn : styles.stockOut}>
                                {prod.inStock ? 'Còn hàng' : 'Liên hệ'}
                              </span>
                            </div>
                          </div>
                        </a>
                      ))}
                    </div>
                  )}
                </div>
              )
            )}

            {isSending && (
              <div className={styles.msgRowBot}>
                <div className={styles.bubbleBot}>Đang tìm sản phẩm và soạn câu trả lời...</div>
              </div>
            )}
          </div>

          <div className={styles.quickChips}>
            {activeQuickPrompts.map(prompt => (
              <button
                key={prompt}
                type="button"
                className={styles.chipBtn}
                disabled={isSending}
                onClick={() => {
                  void sendQuestion(prompt)
                }}
              >
                {prompt}
              </button>
            ))}
          </div>

          <form className={styles.inputBar} onSubmit={handleSubmit}>
            <input
              type="text"
              className={styles.textInput}
              placeholder="Hỏi về sản phẩm, giá, giao hàng..."
              aria-label="Nhập câu hỏi cho trợ lý Tech Store"
              maxLength={400}
              value={input}
              onChange={e => setInput(e.target.value)}
              disabled={isSending}
            />
            <button
              type="submit"
              className={styles.sendBtn}
              disabled={isSending || !input.trim()}
            >
              Gửi
            </button>
          </form>
        </section>
      )}
    </div>
  )
}
