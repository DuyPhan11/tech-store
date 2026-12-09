import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'

let server
let wishlistApiModule
let productCardModule
let userAccountPageModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[wishlistApiModule, productCardModule, userAccountPageModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/wishlistApi.ts'),
    server.ssrLoadModule('/src/features/catalog/ProductCard.tsx'),
    server.ssrLoadModule('/src/features/account/UserAccountPage.tsx'),
  ])
})

after(async () => server?.close())

test('wishlistApi calls GET, POST, DELETE /api/wishlist endpoints', async () => {
  const { wishlistApi } = wishlistApiModule
  const original = globalThis.fetch
  const calls = []

  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), method: init.method || 'GET' })
    if (String(url).endsWith('/wishlist/ids')) {
      return new globalThis.Response(JSON.stringify([11, 15]), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      })
    }
    if (init.method === 'DELETE') {
      return new globalThis.Response(null, { status: 204 })
    }
    if (init.method === 'POST') {
      return new globalThis.Response(
        JSON.stringify({ id: 1, productId: 11, productName: 'Laptop Test', priceVnd: 20000000, inStock: true }),
        { status: 201, headers: { 'Content-Type': 'application/json' } }
      )
    }
    return new globalThis.Response(
      JSON.stringify([{ id: 1, productId: 11, productName: 'Laptop Test', priceVnd: 20000000, inStock: true }]),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    )
  }

  try {
    const list = await wishlistApi.getWishlist()
    assert.equal(list.length, 1)
    assert.equal(list[0].productId, 11)

    const ids = await wishlistApi.getWishlistIds()
    assert.deepEqual(ids, [11, 15])

    const added = await wishlistApi.addToWishlist(11)
    assert.equal(added.productId, 11)

    await wishlistApi.removeFromWishlist(11)

    assert.deepEqual(calls.map(c => c.method), ['GET', 'GET', 'POST', 'DELETE'])
    assert.ok(calls[0].url.endsWith('/api/wishlist'))
    assert.ok(calls[1].url.endsWith('/api/wishlist/ids'))
    assert.ok(calls[2].url.endsWith('/api/wishlist/11'))
    assert.ok(calls[3].url.endsWith('/api/wishlist/11'))
  } finally {
    globalThis.fetch = original
  }
})

test('ProductCard and UserAccountPage wishlist tab render safely in SSR', () => {
  const { ProductCard } = productCardModule
  const { UserAccountPage } = userAccountPageModule

  const cardHtml = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      null,
      createElement(ProductCard, {
        product: {
          id: '11',
          name: 'Laptop Test',
          slug: 'laptop-test',
          priceVnd: 15000000,
          image: 'https://example.com/img.png',
          inStock: true,
        },
      })
    )
  )
  assert.match(cardHtml, /aria-label="Yêu thích"/)

  const accountHtml = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      { initialEntries: ['/account?tab=wishlist'] },
      createElement(UserAccountPage)
    )
  )
  assert.match(accountHtml, /Danh sách sản phẩm yêu thích/)
})
