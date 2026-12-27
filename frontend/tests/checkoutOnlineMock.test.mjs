import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'

let server
let apiClientModule
let checkoutApiModule
let checkoutPageModule
let successPageModule
let buyNowLookupModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[apiClientModule, checkoutApiModule, checkoutPageModule, successPageModule, buyNowLookupModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/apiClient.ts'),
    server.ssrLoadModule('/src/lib/api/checkoutApi.ts'),
    server.ssrLoadModule('/src/features/checkout/CheckoutPage.tsx'),
    server.ssrLoadModule('/src/features/checkout/CheckoutSuccessPage.tsx'),
    server.ssrLoadModule('/src/features/checkout/buyNowLookup.ts'),
  ])
})

after(async () => server?.close())

test('checkoutApi.checkout sends ONLINE_MOCK with mockPaymentSuccess and surfaces 400 failure', async () => {
  const { checkoutApi } = checkoutApiModule
  const { ApiError } = apiClientModule
  const original = globalThis.fetch
  const calls = []
  let shouldFail = false

  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), body: JSON.parse(init.body) })
    if (shouldFail) {
      return new globalThis.Response(
        JSON.stringify({ status: 400, message: 'Thanh toán trực tuyến (giả lập) thất bại.' }),
        { status: 400, headers: { 'Content-Type': 'application/json' } }
      )
    }
    return new globalThis.Response(
      JSON.stringify({
        orderId: 12,
        orderCode: 'ORD-MOCK-1',
        status: 'PENDING',
        paymentMethod: 'ONLINE_MOCK',
        paymentStatus: 'PAID',
        finalAmount: 18990000,
        items: [],
      }),
      { status: 201, headers: { 'Content-Type': 'application/json' } }
    )
  }

  try {
    const okRes = await checkoutApi.checkout({
      source: 'BUY_NOW',
      productId: 1,
      quantity: 1,
      branchId: 1,
      paymentMethod: 'ONLINE_MOCK',
      mockPaymentSuccess: true,
      recipientName: 'Nguyễn Văn A',
      recipientPhone: '0901234567',
      shippingAddress: '123 Lê Lợi, TP.HCM',
    })
    assert.equal(okRes.paymentMethod, 'ONLINE_MOCK')
    assert.equal(okRes.paymentStatus, 'PAID')
    assert.equal(calls[0].body.mockPaymentSuccess, true)

    shouldFail = true
    await assert.rejects(
      checkoutApi.checkout({
        source: 'BUY_NOW',
        productId: 1,
        quantity: 1,
        branchId: 1,
        paymentMethod: 'ONLINE_MOCK',
        mockPaymentSuccess: false,
        recipientName: 'Nguyễn Văn A',
        recipientPhone: '0901234567',
        shippingAddress: '123 Lê Lợi, TP.HCM',
      }),
      err => err instanceof ApiError && err.status === 400 && err.message.includes('thất bại')
    )
    assert.equal(calls[1].body.mockPaymentSuccess, false)
  } finally {
    globalThis.fetch = original
  }
})

test('checkoutApi VNPAY create/confirm and CheckoutSuccessPage render VNPAY/ONLINE_MOCK PAID status', async () => {
  const { checkoutApi } = checkoutApiModule
  const { CheckoutPage } = checkoutPageModule
  const { CheckoutSuccessPage } = successPageModule
  const original = globalThis.fetch
  const calls = []

  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), body: JSON.parse(init.body) })
    if (String(url).includes('/payments/vnpay/create')) {
      return new globalThis.Response(
        JSON.stringify({
          paymentUrl: 'https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=VNP123',
          txnRef: 'VNP123',
          amountVnd: 18990000,
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } }
      )
    }
    return new globalThis.Response(
      JSON.stringify({
        orderId: 25,
        orderCode: 'ORD-VNP-1',
        status: 'PENDING',
        paymentMethod: 'VNPAY',
        paymentStatus: 'PAID',
        finalAmount: 18990000,
        items: [],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    )
  }

  try {
    const created = await checkoutApi.createVnpayPayment({
      source: 'BUY_NOW',
      productId: 1,
      quantity: 1,
      branchId: 1,
      paymentMethod: 'VNPAY',
      recipientName: 'Nguyễn Văn A',
      recipientPhone: '0901234567',
      shippingAddress: '123 Lê Lợi, TP.HCM',
    })
    assert.match(created.paymentUrl, /sandbox\.vnpayment\.vn/)
    assert.equal(created.txnRef, 'VNP123')

    const confirmed = await checkoutApi.confirmVnpayPayment({
      vnp_TxnRef: 'VNP123',
      vnp_ResponseCode: '00',
      vnp_SecureHash: 'abc',
    })
    assert.equal(confirmed.paymentMethod, 'VNPAY')
    assert.equal(confirmed.paymentStatus, 'PAID')
  } finally {
    globalThis.fetch = original
  }

  const checkoutHtml = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(CheckoutPage)))
  assert.match(checkoutHtml, /Đang chuẩn bị thông tin thanh toán/)

  const vnpaySuccessHtml = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      {
        initialEntries: [{
          pathname: '/checkout/success',
          state: {
            orderCode: 'ORD-VNP-99',
            customerName: 'Nguyễn Văn A',
            paymentMethod: 'VNPAY',
            paymentStatus: 'PAID',
            grandTotal: 18990000,
          },
        }],
      },
      createElement(CheckoutSuccessPage)
    )
  )
  assert.match(vnpaySuccessHtml, /VNPay/)
  assert.match(vnpaySuccessHtml, /Đã thanh toán \(PAID\)/)

  const successHtml = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      {
        initialEntries: [{
          pathname: '/checkout/success',
          state: {
            orderCode: 'ORD-MOCK-99',
            customerName: 'Nguyễn Văn A',
            paymentMethod: 'ONLINE_MOCK',
            paymentStatus: 'PAID',
            grandTotal: 18990000,
          },
        }],
      },
      createElement(CheckoutSuccessPage)
    )
  )
  assert.match(successHtml, /Online Mock/)
  assert.match(successHtml, /Đã thanh toán \(PAID\)/)

  const momoSuccessHtml = renderToStaticMarkup(
    createElement(
      MemoryRouter,
      {
        initialEntries: [{
          pathname: '/checkout/success',
          state: {
            orderCode: 'ORD-MOMO-99',
            customerName: 'Nguyễn Văn A',
            paymentMethod: 'MOMO',
            paymentStatus: 'PAID',
            grandTotal: 18990000,
          },
        }],
      },
      createElement(CheckoutSuccessPage)
    )
  )
  assert.match(momoSuccessHtml, /Ví MoMo/)
  assert.match(momoSuccessHtml, /Đã thanh toán \(PAID\)/)
})

test('checkoutApi MOMO create/confirm sends POST to /payments/momo/*', async () => {
  const { checkoutApi } = checkoutApiModule
  const original = globalThis.fetch
  const calls = []

  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), body: JSON.parse(init.body) })
    if (String(url).includes('/payments/momo/create')) {
      return new globalThis.Response(
        JSON.stringify({
          payUrl: 'https://test-payment.momo.vn/v2/gateway/pay?t=MOMO123',
          orderId: 'MOMO123',
          requestId: 'MOMO123',
          amountVnd: 18990000,
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } }
      )
    }
    return new globalThis.Response(
      JSON.stringify({
        orderId: 26,
        orderCode: 'ORD-MOMO-1',
        status: 'PENDING',
        paymentMethod: 'MOMO',
        paymentStatus: 'PAID',
        finalAmount: 18990000,
        items: [],
      }),
      { status: 200, headers: { 'Content-Type': 'application/json' } }
    )
  }

  try {
    const created = await checkoutApi.createMomoPayment({
      source: 'BUY_NOW',
      productId: 1,
      quantity: 1,
      branchId: 1,
      paymentMethod: 'MOMO',
      recipientName: 'Nguyễn Văn A',
      recipientPhone: '0901234567',
      shippingAddress: '123 Lê Lợi, TP.HCM',
    })
    assert.match(created.payUrl, /test-payment\.momo\.vn/)
    assert.equal(created.orderId, 'MOMO123')

    const confirmed = await checkoutApi.confirmMomoPayment({
      orderId: 'MOMO123',
      resultCode: '0',
      signature: 'abc',
    })
    assert.equal(confirmed.paymentMethod, 'MOMO')
    assert.equal(confirmed.paymentStatus, 'PAID')
  } finally {
    globalThis.fetch = original
  }
})

test('resolveBuyNowItem finds product via slug when location.state is lost after login', async () => {
  const { resolveBuyNowItem } = buyNowLookupModule
  let catalogCalled = false
  const item = await resolveBuyNowItem({
    stateProduct: null,
    slugParam: 'san-pham-46',
    productIdParam: '46',
    quantity: 2,
    fetchBySlug: async slug => {
      assert.equal(slug, 'san-pham-46')
      return {
        id: '46',
        slug: 'san-pham-46',
        sku: 'SKU-46',
        name: 'Sản phẩm trang sau',
        categoryId: 'laptop',
        brandId: 'asus',
        priceVnd: 15990000,
        status: 'ACTIVE',
        image: '/img/46.jpg',
        images: [],
        specification: '',
        specifications: [],
        description: '',
        inStock: true,
        maxBranchQuantity: 5,
      }
    },
    fetchCatalogPage: async () => {
      catalogCalled = true
      return { products: [], total: 0, page: 1 }
    },
  })

  assert.equal(catalogCalled, false)
  assert.deepEqual(item, {
    id: '46',
    productId: 46,
    name: 'Sản phẩm trang sau',
    image: '/img/46.jpg',
    priceVnd: 15990000,
    quantity: 2,
    sku: 'SKU-46',
  })
})

test('resolveBuyNowItem scans beyond page 1 to find productId when slug is absent', async () => {
  const { resolveBuyNowItem } = buyNowLookupModule
  const requestedPages = []
  const item = await resolveBuyNowItem({
    stateProduct: null,
    slugParam: null,
    productIdParam: '46',
    quantity: 1,
    fetchBySlug: async () => {
      throw new Error('should not be called')
    },
    fetchCatalogPage: async query => {
      requestedPages.push({ page: query.page, size: query.size })
      if (query.page === 1) {
        return {
          total: 52,
          page: 1,
          products: Array.from({ length: 48 }, (_, idx) => ({
            id: String(idx + 100),
            name: `SP ${idx}`,
            slug: `sp-${idx}`,
            categoryId: 'laptop',
            brandId: 'asus',
            priceVnd: 1000000,
            image: '',
            specification: '',
          })),
        }
      }
      return {
        total: 52,
        page: 2,
        products: [
          {
            id: '46',
            name: 'Sản phẩm 46',
            slug: 'san-pham-46',
            categoryId: 'laptop',
            brandId: 'asus',
            priceVnd: 20990000,
            image: '/img/46.jpg',
            specification: '',
          },
        ],
      }
    },
  })

  assert.deepEqual(requestedPages, [
    { page: 1, size: 48 },
    { page: 2, size: 48 },
  ])
  assert.equal(item?.productId, 46)
  assert.equal(item?.name, 'Sản phẩm 46')
})
