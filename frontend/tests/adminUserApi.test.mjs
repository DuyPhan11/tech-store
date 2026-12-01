import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

// UC15 — Admin Users (ADR-028): API client, helpers, page initial render.

let server
let apiModule
let typesModule
let pageModule
let apiClientModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[apiModule, typesModule, pageModule, apiClientModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/adminUserApi.ts'),
    server.ssrLoadModule('/src/features/admin/users/adminUserTypes.ts'),
    server.ssrLoadModule('/src/features/admin/users/AdminUsersPage.tsx'),
    server.ssrLoadModule('/src/lib/api/apiClient.ts'),
  ])
})

after(async () => server?.close())

function mockFetch(handler) {
  const original = globalThis.fetch
  const calls = []
  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url: String(url), method: init.method ?? 'GET', body: init.body ? JSON.parse(init.body) : undefined })
    const { status = 200, body = {} } = handler(String(url), init)
    return new globalThis.Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
  }
  return { calls, restore: () => { globalThis.fetch = original } }
}

const sampleUser = {
  id: 5, fullName: 'Nhân viên Cửa hàng', email: 'staff@techstore.vn', phone: '0902345678', avatarUrl: null,
  role: 'STAFF', status: 'ACTIVE', createdAt: '2026-11-17T10:00:00', orderCount: 0, totalSpent: 0,
}

test('adminUserApi calls the approved endpoints with query params and bodies', async () => {
  const { adminUserApi } = apiModule
  const mock = mockFetch(url => ({ body: /users(\?|$)/.test(url) ? { items: [sampleUser], page: 0, size: 20, totalElements: 1, totalPages: 1 } : sampleUser }))
  try {
    const page = await adminUserApi.list()
    assert.equal(page.items[0].role, 'STAFF')
    await adminUserApi.list({ q: '  nguyen van ', role: 'STAFF', status: 'LOCKED', page: 1, size: 20 })
    await adminUserApi.list({ q: '  ', role: null, status: null, page: 0 })
    await adminUserApi.get(5)
    await adminUserApi.updateStatus(5, 'LOCKED')
    await adminUserApi.updateRole(5, 'ADMIN')

    assert.deepEqual(mock.calls.map(c => [c.method, c.url]), [
      ['GET', '/api/admin/users'],
      ['GET', '/api/admin/users?q=nguyen+van&role=STAFF&status=LOCKED&page=1&size=20'],
      ['GET', '/api/admin/users'],
      ['GET', '/api/admin/users/5'],
      ['PATCH', '/api/admin/users/5/status'],
      ['PUT', '/api/admin/users/5/role'],
    ])
    assert.deepEqual(mock.calls[4].body, { status: 'LOCKED' })
    assert.deepEqual(mock.calls[5].body, { role: 'ADMIN' })
  } finally {
    mock.restore()
  }
})

test('adminUserApi surfaces 409 self/last-admin conflicts and 403 locked-account errors as ApiError', async () => {
  const { adminUserApi } = apiModule
  const { ApiError } = apiClientModule
  const cases = [
    [409, { status: 409, message: 'Bạn không thể tự khóa hoặc mở khóa tài khoản của chính mình' },
      () => adminUserApi.updateStatus(1, 'LOCKED'), err => /chính mình/.test(err.message)],
    [409, { status: 409, message: 'Không thể hạ quyền quản trị viên đang hoạt động cuối cùng của hệ thống' },
      () => adminUserApi.updateRole(1, 'STAFF'), err => /cuối cùng/.test(err.message)],
    [403, { status: 403, message: 'Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.' },
      () => adminUserApi.list(), err => /bị khóa/.test(err.message)],
  ]
  for (const [status, body, call, check] of cases) {
    const mock = mockFetch(() => ({ status, body }))
    try {
      await assert.rejects(call(), err => err instanceof ApiError && err.status === status && check(err))
    } finally {
      mock.restore()
    }
  }
})

test('userActions hides self actions and only offers STAFF ↔ ADMIN role changes', () => {
  const { userActions, formatDate, ROLE_LABELS } = typesModule
  assert.deepEqual(userActions({ id: 1, role: 'ADMIN', status: 'ACTIVE' }, 1), { canToggleLock: false, roleTarget: null })
  assert.deepEqual(userActions({ id: 2, role: 'ADMIN', status: 'ACTIVE' }, 1), { canToggleLock: true, roleTarget: 'STAFF' })
  assert.deepEqual(userActions({ id: 3, role: 'STAFF', status: 'LOCKED' }, 1), { canToggleLock: true, roleTarget: 'ADMIN' })
  assert.deepEqual(userActions({ id: 4, role: 'CUSTOMER', status: 'ACTIVE' }, 1), { canToggleLock: true, roleTarget: null })
  assert.equal(formatDate('2026-11-17T10:00:00'), '17/11/2026')
  assert.equal(ROLE_LABELS.ADMIN, 'Quản trị viên')
})

test('AdminUsersPage starts in a loading state without mock data', () => {
  const { AdminUsersPage } = pageModule
  const html = renderToStaticMarkup(createElement(AdminUsersPage))
  assert.match(html, /Quản lý người dùng &amp; khách hàng/)
  assert.match(html, /Đang tải danh sách tài khoản/)
  assert.match(html, /Tất cả vai trò/)
  assert.match(html, /Vai trò/)
  assert.doesNotMatch(html, /Nguyễn Văn A|customer@techstore\.vn/)
  assert.match(html, /Vùng nội dung/)
})
