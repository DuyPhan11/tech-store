import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'

let server
let chatApiModule
let chatWidgetModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[chatApiModule, chatWidgetModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/chatApi.ts'),
    server.ssrLoadModule('/src/features/chat/ChatWidget.tsx'),
  ])
})

after(async () => server?.close())

test('chatApi.sendMessage sends POST /api/chat with message and history', async () => {
  const { chatApi } = chatApiModule
  const original = globalThis.fetch
  const calls = []

  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), method: init.method, body: JSON.parse(init.body) })
    return new globalThis.Response(
      JSON.stringify({
        reply: 'Tech Store gợi ý Laptop Asus Vivobook Go 14.',
        suggestedProducts: [
          {
            productId: 11,
            name: 'Laptop Asus Vivobook Go 14',
            slug: 'laptop-asus-vivobook-go-14',
            brandName: 'ASUS',
            priceVnd: 20990000,
            imageUrl: null,
            inStock: true,
          },
        ],
        usedAi: true,
        quickReplies: ['Laptop cấu hình cao', 'Chính sách giao hàng'],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    )
  }

  try {
    const res = await chatApi.sendMessage('Laptop dưới 22 triệu', [{ role: 'user', text: 'Xin chào' }])
    assert.equal(calls.length, 1)
    assert.ok(calls[0].url.endsWith('/api/chat'))
    assert.equal(calls[0].method, 'POST')
    assert.equal(calls[0].body.message, 'Laptop dưới 22 triệu')
    assert.equal(calls[0].body.history.length, 1)
    assert.equal(res.suggestedProducts.length, 1)
    assert.equal(res.usedAi, true)
    assert.deepEqual(res.quickReplies, ['Laptop cấu hình cao', 'Chính sách giao hàng'])
  } finally {
    globalThis.fetch = original
  }
})

test('ChatWidget renders floating launcher button safely in SSR', () => {
  const { ChatWidget } = chatWidgetModule
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ChatWidget)))
  assert.match(html, /Tư vấn Tech Store/)
})
