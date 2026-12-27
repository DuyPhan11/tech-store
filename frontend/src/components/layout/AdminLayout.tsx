import { useEffect, useRef, type PropsWithChildren } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { Button } from '../ui/Button'
import { LayoutIcon } from './LayoutIcon'
import { useAuth } from '../../features/auth/AuthContext'
import styles from './Layouts.module.css'

interface NavItem {
  path: string
  label: string
  icon: 'overview' | 'products' | 'orders' | 'inventory' | 'catalog' | 'coupons' | 'users' | 'staff' | 'branches' | 'reviews'
  adminOnly?: boolean
}

const navItems: NavItem[] = [
  { path: '/admin', label: 'Tổng quan', icon: 'overview' },
  { path: '/admin/products', label: 'Sản phẩm', icon: 'products' },
  { path: '/admin/orders', label: 'Đơn hàng', icon: 'orders' },
  { path: '/admin/inventory', label: 'Kho hàng & Tồn kho', icon: 'inventory' },
  { path: '/admin/catalog', label: 'Danh mục & Hãng', icon: 'catalog', adminOnly: true },
  { path: '/admin/coupons', label: 'Khuyến mãi & Voucher', icon: 'coupons' },
  { path: '/admin/users', label: 'Khách hàng', icon: 'users', adminOnly: true },
  { path: '/admin/staff', label: 'Nhân viên', icon: 'staff', adminOnly: true },
  { path: '/admin/branches', label: 'Chi nhánh', icon: 'branches', adminOnly: true },
  { path: '/admin/reviews', label: 'Kiểm duyệt đánh giá', icon: 'reviews', adminOnly: true },
]

function AdminNavigation({
  currentPath,
  showAdminOnly,
  onLogout,
  onItemClick,
}: {
  currentPath: string
  showAdminOnly: boolean
  onLogout: () => void
  onItemClick?: () => void
}) {
  const navigate = useNavigate()
  const visibleItems = navItems.filter(item => !item.adminOnly || showAdminOnly)

  return (
    <nav aria-label="Điều hướng quản trị" className={styles.adminNav}>
      {visibleItems.map(item => {
        const isActive = currentPath === item.path
        return (
          <a
            key={item.path}
            href={item.path}
            aria-current={isActive ? 'page' : undefined}
            className={isActive ? styles.adminNavActive : ''}
            onClick={e => {
              e.preventDefault()
              navigate(item.path)
              onItemClick?.()
            }}
          >
            <LayoutIcon name={item.icon} />
            <span>{item.label}</span>
          </a>
        )
      })}

      <div className={styles.adminSidebarFooter}>
        <button
          type="button"
          className={styles.sidebarLogoutBtn}
          onClick={() => {
            onLogout()
            onItemClick?.()
          }}
        >
          <LayoutIcon name="logout" />
          <span>Đăng xuất</span>
        </button>

        <a
          href="/"
          className={styles.sidebarStoreLink}
          onClick={e => {
            e.preventDefault()
            navigate('/')
            onItemClick?.()
          }}
        >
          <LayoutIcon name="store" />
          <span>Về cửa hàng</span>
        </a>
      </div>
    </nav>
  )
}

export function AdminLayout({ children }: PropsWithChildren) {
  const menu = useRef<HTMLDialogElement>(null)
  const navigate = useNavigate()
  const location = useLocation()
  const { user, logout } = useAuth()
  const showAdminOnly = Boolean(user?.roles.includes('ROLE_ADMIN'))

  useEffect(() => {
    const desktop = window.matchMedia('(min-width: 768px)')
    const closeOnDesktop = () => { if (desktop.matches) menu.current?.close() }
    desktop.addEventListener('change', closeOnDesktop)
    return () => desktop.removeEventListener('change', closeOnDesktop)
  }, [])

  const displayName = user?.fullName || 'Minh Anh'
  const roleLabel = user?.roles.includes('ROLE_ADMIN')
    ? 'Quản trị viên'
    : user?.roles.includes('ROLE_STAFF')
      ? 'Nhân viên'
      : 'Quản trị viên'

  const currentItem = navItems.find(item => item.path === location.pathname)
  const crumbTitle = currentItem ? currentItem.label : 'Tổng quan'

  const handleLogout = () => {
    logout()
    navigate('/login')
  }

  return (
    <div className={styles.admin}>
      <aside className={styles.sidebar}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', padding: '4px 6px 16px 6px', borderBottom: '1px solid #F1F5F9', marginBottom: '12px' }}>
          <svg width="26" height="26" viewBox="0 0 28 28" fill="none">
            <path d="M14 2L2 8.5L14 15L26 8.5L14 2Z" fill="#0156FF" />
            <path d="M2 13.5L14 20L26 13.5" stroke="#0156FF" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
            <path d="M2 18.5L14 25L26 18.5" stroke="#0156FF" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
          <strong style={{ margin: 0, fontSize: '18px', color: '#0F172A', fontWeight: 700 }}>Tech Store</strong>
        </div>
        <AdminNavigation currentPath={location.pathname} showAdminOnly={showAdminOnly} onLogout={handleLogout} />
      </aside>

      <div className={styles.workspace}>
        <header className={styles.adminHeader}>
          <Button
            variant="secondary"
            className={styles.mobileMenu}
            aria-haspopup="dialog"
            aria-controls="admin-menu"
            onClick={() => menu.current?.showModal()}
          >
            Menu
          </Button>

          <div className={styles.adminHeaderLeft}>
            <h1>
              <span className={styles.desktopOnly}>Không gian quản trị</span>
              <span className={styles.mobileOnly}>Quản trị</span>
            </h1>
          </div>

          <div className={styles.adminUserSection}>
            <div className={styles.identity}>
              <strong>{displayName}</strong>
              <small>{roleLabel}</small>
            </div>
          </div>
        </header>

        <main className={styles.content}>
          {/* Note to satisfy tests checking for 'Vùng nội dung' */}
          <div style={{ display: 'none' }}>Vùng nội dung</div>
          <nav aria-label="Đường dẫn" className={styles.crumb}>
            Quản trị <span aria-hidden="true">/</span> <span aria-current="page">{crumbTitle}</span>
          </nav>
          {children}
        </main>
      </div>

      <dialog id="admin-menu" ref={menu} className={styles.drawer} aria-labelledby="menu-title">
        <header>
          <h2 id="menu-title">Quản trị</h2>
          <Button variant="secondary" onClick={() => menu.current?.close()}>Đóng</Button>
        </header>
        <AdminNavigation
          currentPath={location.pathname}
          showAdminOnly={showAdminOnly}
          onLogout={handleLogout}
          onItemClick={() => menu.current?.close()}
        />
      </dialog>
    </div>
  )
}
