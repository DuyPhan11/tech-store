import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { renderToStaticMarkup } from 'react-dom/server'
import { createElement } from 'react'
import { matchRoutes, MemoryRouter } from 'react-router'
import { createServer } from 'vite'

let server
let routes
let AdminLayoutComponent
let AuthProviderComponent

before(async () => {
  server = await createServer({
    server: { middlewareMode: true, hmr: false },
    appType: 'custom',
  })
  const [routesMod, layoutMod, authMod] = await Promise.all([
    server.ssrLoadModule('/src/app/routes.tsx'),
    server.ssrLoadModule('/src/components/layout/AdminLayout.tsx'),
    server.ssrLoadModule('/src/features/auth/AuthContext.tsx'),
  ])
  routes = routesMod.routes
  AdminLayoutComponent = layoutMod.AdminLayout
  AuthProviderComponent = authMod.AuthProvider
})

after(async () => server?.close())

function renderRoute(path) {
  return renderToStaticMarkup(createElement(MemoryRouter, { initialEntries: [path] }, matchRoutes(routes, path)[0].route.element))
}

test('public catalog route starts with loading state inside the customer shell', () => {
  const html = renderRoute('/products')
  assert.match(html, /Danh sách sản phẩm/)
  assert.match(html, /Đang tải danh sách sản phẩm/)
  assert.match(html, /action="\/products"/)
  assert.match(html, /<footer/)
})

test('public product detail route starts with loading state inside the customer shell', () => {
  const html = renderRoute('/products/nova-14')
  assert.match(html, /Đang tải thông tin sản phẩm/)
  assert.match(html, /<footer/)
})

test('customer home renders the catalog sections and local anchors without placeholder promo blocks', () => {
  const html = renderRoute('/')
  assert.match(html, /type="search"/)
  assert.match(html, /aria-label="Danh mục sản phẩm"/)
  assert.match(html, /Sản phẩm nổi bật/)
  assert.match(html, /Khám phá thêm sản phẩm/)
  assert.match(html, /Xem thêm sản phẩm/)
  assert.doesNotMatch(html, /Hoàng Long|Hỗ trợ kỹ thuật 24\/7|giá trên trang dùng để minh họa/)
  assert.doesNotMatch(html, /Nova Lite|Vùng nội dung/)
  for (const [, target] of html.matchAll(/href="#([^"]+)"/g)) {
    assert.ok(html.includes(`id="${target}"`))
  }
  assert.match(html, /<footer/)
  assert.doesNotMatch(html, /href="\/(login|cart)"/)
})

test('admin shell renders sidebar, breadcrumb and a closed mobile menu', () => {
  const html = renderRoute('/admin')
  assert.match(html, /<aside/)
  assert.match(html, /aria-label="Đường dẫn"/)
  assert.match(html, /Vùng nội dung/)
  assert.match(html, /aria-controls="admin-menu"/)
  assert.match(html, /<dialog id="admin-menu"/)
  assert.doesNotMatch(html, /<dialog[^>]* open/)
})

test('admin management sub-routes render with consistent navigation and table structure', () => {
  // Test Products sub-route
  const productsHtml = renderRoute('/admin/products')
  assert.match(productsHtml, /Quản lý sản phẩm/)
  assert.match(productsHtml, /Thêm sản phẩm mới/)
  // UC11: dữ liệu lấy từ API thật, render đầu tiên ở trạng thái tải — không còn dữ liệu mock
  assert.match(productsHtml, /Đang tải danh sách sản phẩm/)
  assert.doesNotMatch(productsHtml, /MSI-PRO-16/)

  // Test Orders sub-route
  const ordersHtml = renderRoute('/admin/orders')
  assert.match(ordersHtml, /Quản lý đơn hàng/)
  // UC14: dữ liệu lấy từ API thật, render đầu tiên ở trạng thái tải — không còn dữ liệu mock
  assert.match(ordersHtml, /Đang tải danh sách đơn hàng/)
  assert.doesNotMatch(ordersHtml, /TS-100245/)
  assert.match(ordersHtml, /Chờ xác nhận/)

  // Test Inventory sub-route
  const invHtml = renderRoute('/admin/inventory')
  assert.match(invHtml, /Quản lý kho hàng &amp; Tồn kho/)
  assert.match(invHtml, /Điều chuyển kho/)
})

test('an unknown route does not match a placeholder', () => {
  assert.equal(matchRoutes(routes, '/unknown'), null)
})

test('dev gallery renders the accessible control states and both badge families', () => {
  const matches = matchRoutes(routes, '/__dev/components')
  const html = renderToStaticMarkup(matches[0].route.element)
  assert.match(html, /<button[^>]*disabled=""[^>]*aria-busy="true"/)
  assert.match(html, /aria-invalid="true"/)
  const errorId = html.match(/aria-describedby="([^"]+)"/)[1]
  assert.ok(html.includes(`id="${errorId}"`))
  assert.match(html, /Đã hủy thanh toán/)
  assert.match(html, /Đã hoàn tiền/)
  assert.match(html, /<dialog[^>]*aria-labelledby=/)
})

test('admin navigation hides ADMIN-only links when signed in as ROLE_STAFF and shows all for ROLE_ADMIN', () => {
  const renderWithUser = user =>
    renderToStaticMarkup(
      createElement(
        MemoryRouter,
        { initialEntries: ['/admin'] },
        createElement(
          AuthProviderComponent,
          { initialUser: user, initialToken: 'test-token' },
          createElement(AdminLayoutComponent, null, createElement('div', null, 'Body')),
        ),
      ),
    )

  const staffHtml = renderWithUser({
    id: 2,
    fullName: 'Nhân viên Bán hàng',
    email: 'staff@techstore.vn',
    roles: ['ROLE_STAFF'],
  })
  assert.match(staffHtml, /Tổng quan/)
  assert.match(staffHtml, /Sản phẩm/)
  assert.match(staffHtml, /Đơn hàng/)
  assert.match(staffHtml, /Kho hàng &amp; Tồn kho/)
  assert.match(staffHtml, /Khuyến mãi &amp; Voucher/)
  assert.doesNotMatch(staffHtml, /href="\/admin\/catalog"/)
  assert.doesNotMatch(staffHtml, /href="\/admin\/users"/)
  assert.doesNotMatch(staffHtml, /href="\/admin\/staff"/)
  assert.doesNotMatch(staffHtml, /href="\/admin\/branches"/)
  assert.doesNotMatch(staffHtml, /href="\/admin\/reviews"/)

  const adminHtml = renderWithUser({
    id: 1,
    fullName: 'Quản trị viên',
    email: 'admin@techstore.vn',
    roles: ['ROLE_ADMIN'],
  })
  assert.match(adminHtml, /Danh mục &amp; Hãng/)
  assert.match(adminHtml, /Khách hàng/)
  assert.match(adminHtml, /Nhân viên/)
  assert.match(adminHtml, /Chi nhánh/)
  assert.match(adminHtml, /Kiểm duyệt đánh giá/)

  // Đăng xuất nằm ở sidebar ngay phía trên Về cửa hàng và không còn nằm trong topbar header
  const logoutIdx = adminHtml.indexOf('Đăng xuất')
  const storeIdx = adminHtml.indexOf('Về cửa hàng')
  const headerStart = adminHtml.indexOf('<header')
  const headerEnd = adminHtml.indexOf('</header>', headerStart)
  const headerHtml = adminHtml.slice(headerStart, headerEnd)
  assert.ok(logoutIdx > -1 && storeIdx > logoutIdx)
  assert.doesNotMatch(headerHtml, /Đăng xuất/)
  assert.doesNotMatch(headerHtml, /class="[^"]*avatar/)
})
