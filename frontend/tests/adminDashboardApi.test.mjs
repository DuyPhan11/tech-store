import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { createServer } from 'vite'

// UC17 — Dashboard (ADR-030): API client, hàm hiển thị %, VND, biểu đồ; render ban đầu không còn mock.

let server
let apiModule
let typesModule
let pageModule
let apiClientModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[apiModule, typesModule, pageModule, apiClientModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/dashboardApi.ts'),
    server.ssrLoadModule('/src/features/admin/dashboard/dashboardTypes.ts'),
    server.ssrLoadModule('/src/features/admin/dashboard/AdminDashboard.tsx'),
    server.ssrLoadModule('/src/lib/api/apiClient.ts'),
  ])
})

after(async () => server?.close())

function mockFetch(handler) {
  const original = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), method: init.method ?? 'GET' })
    const { status = 200, body = {} } = handler(String(url))
    return new globalThis.Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
  }
  return { calls, restore: () => { globalThis.fetch = original } }
}

test('dashboardApi.get builds the approved query and surfaces 400/404/403 as ApiError', async () => {
  const { dashboardApi } = apiModule
  const { ApiError } = apiClientModule
  const ok = mockFetch(() => ({ body: { days: 7, summary: {}, revenueByDay: [] } }))
  try {
    await dashboardApi.get()
    await dashboardApi.get({ days: 30 })
    await dashboardApi.get({ days: 90, branchId: 2 })
    await dashboardApi.get({ days: 7, branchId: null })
    assert.deepEqual(ok.calls.map(c => [c.method, c.url]), [
      ['GET', '/api/admin/dashboard'],
      ['GET', '/api/admin/dashboard?days=30'],
      ['GET', '/api/admin/dashboard?days=90&branchId=2'],
      ['GET', '/api/admin/dashboard?days=7'],
    ])
  } finally {
    ok.restore()
  }
  for (const [status, message] of [[400, 'Khoảng thời gian chỉ nhận 7, 30 hoặc 90 ngày'], [404, 'Không tìm thấy chi nhánh: 9'], [403, 'Bạn không có quyền']]) {
    const bad = mockFetch(() => ({ status, body: { status, message } }))
    try {
      await assert.rejects(dashboardApi.get({ days: 7 }), err => err instanceof ApiError && err.status === status && err.message === message)
    } finally {
      bad.restore()
    }
  }
})

test('formatChange shows sign and null when there is no previous period', () => {
  const { formatChange } = typesModule
  assert.equal(formatChange(50), '+50%')
  assert.equal(formatChange(12.5), '+12,5%')
  assert.equal(formatChange(-40), '-40%')
  assert.equal(formatChange(0), '0%')
  assert.equal(formatChange(null), null)
  assert.equal(formatChange(undefined), null)
})

test('VND formatting: full currency and short chart labels', () => {
  const { formatVnd, formatShortVnd } = typesModule
  assert.match(formatVnd(28490000), /^28\.490\.000\s?₫$/)
  assert.match(formatVnd(0), /^0\s?₫$/)
  assert.match(formatVnd(null), /^0\s?₫$/)
  assert.match(formatVnd(1899000.4), /^1\.899\.000\s?₫$/)
  assert.equal(formatShortVnd(0), '0')
  assert.equal(formatShortVnd(1250000), '1,3 tr')
  assert.equal(formatShortVnd(2500000000), '2,5 tỷ')
  assert.equal(formatShortVnd(350000), '350k')
})

test('bar heights scale to the busiest day; empty days stay at 0; labels are sparse for long ranges', () => {
  const { barHeights, dayLabel, showDayLabel } = typesModule
  assert.deepEqual(barHeights([0, 100, 50, 1]), [0, 100, 50, 2])
  assert.deepEqual(barHeights([0, 0, 0]), [0, 0, 0])
  assert.equal(dayLabel('2026-11-29', true), 'CN 29/11')
  assert.equal(dayLabel('2026-11-30', true), 'T2 30/11')
  assert.equal(dayLabel('2026-12-01', true), 'T3 01/12')
  assert.equal(dayLabel('2026-12-01', false), '01/12')
  assert.equal([...Array(7).keys()].filter(i => showDayLabel(i, 7)).length, 7)
  assert.deepEqual([...Array(30).keys()].filter(i => showDayLabel(i, 30)), [0, 5, 10, 15, 20, 25, 29])
  assert.deepEqual([...Array(90).keys()].filter(i => showDayLabel(i, 90)), [0, 15, 30, 45, 60, 75, 89])
})

test('AdminDashboard starts in loading state with filters, no mock data and no fake export button', () => {
  const { AdminDashboard } = pageModule
  const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(AdminDashboard)))
  assert.match(html, /Tổng quan hệ thống \(Dashboard\)/)
  assert.match(html, /Đang tải dữ liệu/)
  assert.match(html, /7 ngày gần nhất/)
  assert.match(html, /30 ngày gần nhất/)
  assert.match(html, /Tất cả chi nhánh/)
  assert.match(html, /Top sản phẩm bán chạy/)
  assert.doesNotMatch(html, /1\.285\.450\.000|Cầu Giấy|Hải Châu|142 tr/)
  assert.doesNotMatch(html, /Xuất báo cáo/)
  assert.match(html, /Vùng nội dung/)
})
