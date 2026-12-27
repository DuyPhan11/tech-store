import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

// UC16 — Admin Staff (ADR-029): API client, branch manager API, form validation, page initial render.

let server
let staffApiModule
let branchApiModule
let typesModule
let pageModule
let apiClientModule

before(async () => {
  server = await createServer({ server: { middlewareMode: true, hmr: false }, appType: 'custom' })
  ;[staffApiModule, branchApiModule, typesModule, pageModule, apiClientModule] = await Promise.all([
    server.ssrLoadModule('/src/lib/api/adminStaffApi.ts'),
    server.ssrLoadModule('/src/lib/api/adminBranchApi.ts'),
    server.ssrLoadModule('/src/features/admin/staff/adminStaffTypes.ts'),
    server.ssrLoadModule('/src/features/admin/staff/AdminStaffPage.tsx'),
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

const sampleStaff = {
  id: 2, fullName: 'Nhân viên Cửa hàng', email: 'staff@techstore.vn', phone: '0902345678', role: 'STAFF',
  status: 'ACTIVE', branchId: 1, branchName: 'Chi nhánh Quận 1', isBranchManager: false, createdAt: '2026-11-17T10:00:00',
}

test('adminStaffApi and adminBranchApi.setManager call the approved endpoints', async () => {
  const { adminStaffApi } = staffApiModule
  const { adminBranchApi } = branchApiModule
  const mock = mockFetch(url => ({
    body: /staff(\?|$)/.test(url) ? { items: [sampleStaff], page: 0, size: 20, totalElements: 1, totalPages: 1 } : sampleStaff,
  }))
  try {
    await adminStaffApi.list()
    await adminStaffApi.list({ q: '  long ', role: 'STAFF', branchId: 2, status: 'ACTIVE', page: 1, size: 100 })
    await adminStaffApi.get(2)
    const createPayload = { fullName: 'B', email: 'b@techstore.vn', phone: '0912345678', password: 'Matkhau123', role: 'STAFF', branchId: 1 }
    await adminStaffApi.create(createPayload)
    await adminStaffApi.update(2, { fullName: 'B2', phone: '0912345679', branchId: 2 })
    await adminBranchApi.setManager(1, 2)
    await adminBranchApi.setManager(1, null)

    assert.deepEqual(mock.calls.map(c => [c.method, c.url]), [
      ['GET', '/api/admin/staff'],
      ['GET', '/api/admin/staff?q=long&role=STAFF&branchId=2&status=ACTIVE&page=1&size=100'],
      ['GET', '/api/admin/staff/2'],
      ['POST', '/api/admin/staff'],
      ['PUT', '/api/admin/staff/2'],
      ['PUT', '/api/admin/branches/1/manager'],
      ['PUT', '/api/admin/branches/1/manager'],
    ])
    assert.deepEqual(mock.calls[3].body, createPayload)
    assert.deepEqual(mock.calls[4].body, { fullName: 'B2', phone: '0912345679', branchId: 2 })
    assert.deepEqual(mock.calls[5].body, { managerId: 2 })
    assert.deepEqual(mock.calls[6].body, { managerId: null })
  } finally {
    mock.restore()
  }
})

test('adminStaffApi surfaces 409 duplicates/inactive branch and 400 field errors as ApiError', async () => {
  const { adminStaffApi } = staffApiModule
  const { ApiError } = apiClientModule
  const payload = { fullName: 'B', email: 'customer@techstore.vn', phone: '0912345678', password: 'Matkhau123', role: 'STAFF', branchId: 1 }
  const cases = [
    [409, { status: 409, message: 'Email customer@techstore.vn đã được sử dụng bởi một tài khoản khác' }, err => /đã được sử dụng/.test(err.message)],
    [409, { status: 409, message: 'Chi nhánh Kho bảo trì đang ngừng hoạt động, không thể gán nhân viên' }, err => /ngừng hoạt động/.test(err.message)],
    [400, { status: 400, message: 'Dữ liệu gửi lên không hợp lệ', errors: { password: 'Mật khẩu 8–100 ký tự, gồm cả chữ và số' } },
      err => /chữ và số/.test(err.errors?.password ?? '')],
  ]
  for (const [status, body, check] of cases) {
    const mock = mockFetch(() => ({ status, body }))
    try {
      await assert.rejects(adminStaffApi.create(payload), err => err instanceof ApiError && err.status === status && check(err))
    } finally {
      mock.restore()
    }
  }
})

test('validateStaffForm mirrors the backend rules', () => {
  const { validateStaffForm, formatDate, STAFF_ROLE_LABELS } = typesModule
  const ok = { fullName: 'Trần B', email: 'b@techstore.vn', phone: '0912345678', password: 'Matkhau123', role: 'STAFF', branchId: '1' }
  assert.deepEqual(validateStaffForm(ok, 'create'), {})
  assert.deepEqual(validateStaffForm({ ...ok, role: 'ADMIN', branchId: '' }, 'create'), {})
  assert.ok(validateStaffForm({ ...ok, branchId: '' }, 'create').branchId)
  assert.ok(validateStaffForm({ ...ok, password: 'abcdefgh' }, 'create').password)
  assert.ok(validateStaffForm({ ...ok, password: '1234567' }, 'create').password)
  assert.ok(validateStaffForm({ ...ok, email: 'khong-phai-email' }, 'create').email)
  assert.ok(validateStaffForm({ ...ok, phone: '12345' }, 'create').phone)
  assert.ok(validateStaffForm({ ...ok, fullName: '  ' }, 'create').fullName)
  // Sửa: không kiểm tra email/mật khẩu
  assert.deepEqual(validateStaffForm({ ...ok, email: '', password: '' }, 'edit'), {})
  assert.equal(formatDate('2026-11-17T10:00:00'), '17/11/2026')
  assert.match(STAFF_ROLE_LABELS.ADMIN, /Quản trị viên/)
})

test('AdminStaffPage starts in a loading state without mock data', () => {
  const { AdminStaffPage } = pageModule
  const html = renderToStaticMarkup(createElement(AdminStaffPage))
  assert.match(html, /Quản lý nhân viên &amp; Phân quyền/)
  assert.match(html, /Đang tải danh sách nhân viên/)
  assert.match(html, /Tất cả chi nhánh/)
  assert.match(html, /Chi nhánh công tác/)
  assert.doesNotMatch(html, /Nguyễn Hoàng Long<\/strong>|INACTIVE/)
  assert.match(html, /Vùng nội dung/)
})
