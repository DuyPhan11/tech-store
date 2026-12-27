import { useEffect, useRef, useState } from 'react'
import type { PropsWithChildren } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { LayoutIcon } from './LayoutIcon'
import { MinicartFlyout } from './MinicartFlyout'
import { MegaMenuFlyout } from './MegaMenuFlyout'
import { ChatWidget } from '../../features/chat/ChatWidget'
import { useAuth } from '../../features/auth/AuthContext'
import { cartApi } from '../../lib/api/cartApi'
import { catalogApi } from '../../lib/api/catalogApi'
import type { CartResponse } from '../../features/cart/cartTypes'
import styles from './Layouts.module.css'

const DEFAULT_PARENT_CATEGORIES: Array<{ name: string; slug: string }> = [
  { name: 'Laptop', slug: 'laptop' },
  { name: 'Điện thoại', slug: 'dien-thoai' },
  { name: 'Màn hình', slug: 'man-hinh' },
  { name: 'Âm thanh', slug: 'am-thanh' },
  { name: 'Phụ kiện', slug: 'phu-kien' },
]

export function CustomerLayout({ children }: PropsWithChildren) {
  const location = useLocation()
  const navigate = useNavigate()
  const { user, isAuthenticated, logout } = useAuth()
  const currentSearch = new URLSearchParams(location.search).get('q') ?? ''

  const [isMegaMenuOpen, setIsMegaMenuOpen] = useState(false)
  const [activeMegaParent, setActiveMegaParent] = useState<string>('laptop')
  const [parentSlugsWithChildren, setParentSlugsWithChildren] = useState<string[]>(['laptop'])
  const [isCartOpen, setIsCartOpen] = useState(false)
  const [cart, setCart] = useState<CartResponse | null>(null)
  const [parentCategories, setParentCategories] = useState<Array<{ name: string; slug: string }>>(DEFAULT_PARENT_CATEGORIES)
  const [searchFocused, setSearchFocused] = useState(false)
  const megaTimeoutRef = useRef<number | null>(null)
  const cartTimeoutRef = useRef<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    catalogApi.getCategories(controller.signal)
      .then(list => {
        const parents = list
          .filter(c => !c.parentSlug)
          .map(c => ({ name: c.name, slug: c.slug }))
        const withChildren = Array.from(
          new Set(list.map(c => c.parentSlug).filter((slug): slug is string => Boolean(slug)))
        )
        if (parents.length > 0) {
          setParentCategories(parents)
        }
        if (withChildren.length > 0) {
          setParentSlugsWithChildren(withChildren)
        }
      })
      .catch(() => {
        // Keep fallback parent categories when offline or in unit tests
      })
    return () => controller.abort()
  }, [])

  // Cập nhật giỏ hàng khi đăng nhập, chuyển trang, hoặc có sự kiện thêm/sửa giỏ hàng
  useEffect(() => {
    if (isAuthenticated) {
      cartApi.getCart()
        .then(res => setCart(res))
        .catch(() => setCart(null))
    } else {
      setCart(null)
      setIsCartOpen(false)
    }
  }, [isAuthenticated, location.pathname])

  useEffect(() => {
    const handleCartUpdated = (event: Event) => {
      const custom = event as CustomEvent<CartResponse | undefined>
      if (custom.detail) {
        setCart(custom.detail)
      } else if (isAuthenticated) {
        cartApi.getCart()
          .then(res => setCart(res))
          .catch(() => {})
      }
    }
    window.addEventListener('techstore:cart-updated', handleCartUpdated)
    return () => window.removeEventListener('techstore:cart-updated', handleCartUpdated)
  }, [isAuthenticated])

  const handleMinicartRemove = async (itemId: number) => {
    try {
      const updated = await cartApi.removeItem(itemId)
      setCart(updated)
    } catch {
      // ignore
    }
  }

  // Tự động đóng MegaMenu và MiniCart mỗi khi chuyển route / URL thay đổi
  useEffect(() => {
    if (megaTimeoutRef.current) clearTimeout(megaTimeoutRef.current)
    if (cartTimeoutRef.current) clearTimeout(cartTimeoutRef.current)
    setIsMegaMenuOpen(false)
    setIsCartOpen(false)
  }, [location.pathname, location.search])

  const handleMegaNavigate = (path: string) => {
    if (megaTimeoutRef.current) clearTimeout(megaTimeoutRef.current)
    setIsMegaMenuOpen(false)
    navigate(path)
  }

  const handleCartNavigate = (path: string) => {
    if (cartTimeoutRef.current) clearTimeout(cartTimeoutRef.current)
    setIsCartOpen(false)
    navigate(path)
  }

  const handleMegaEnter = (parentSlug?: string) => {
    if (megaTimeoutRef.current) clearTimeout(megaTimeoutRef.current)
    if (parentSlug) {
      setActiveMegaParent(parentSlug)
    }
    setIsMegaMenuOpen(true)
  }

  const handleMegaLeave = () => {
    megaTimeoutRef.current = window.setTimeout(() => {
      setIsMegaMenuOpen(false)
    }, 150)
  }

  const handleCartEnter = () => {
    if (!isAuthenticated) return
    if (cartTimeoutRef.current) clearTimeout(cartTimeoutRef.current)
    setIsCartOpen(true)
  }

  const handleCartLeave = () => {
    cartTimeoutRef.current = window.setTimeout(() => {
      setIsCartOpen(false)
    }, 150)
  }

  return (
    <div className={styles.customer}>
      {/* 1. Tech Store Top Bar (Deep Black #020202) */}
      <div className={styles.topBar}>
        <div className={styles.topBarInner}>
          <div className={styles.topBarCenter}>
            <span>Miễn phí vận chuyển toàn quốc · Bảo hành chính hãng tại showroom</span>
            <a href="/faqs" className={styles.topBarContactLink}>Xem chính sách</a>
          </div>

          <div className={styles.topBarRight}>
            <span className={styles.topBarPhone}>Tech Store</span>
          </div>
        </div>
      </div>

      {/* 2. Tech Store Main Header & Navigation (White #FFFFFF) */}
      <header className={styles.customerHeader}>
        <div className={styles.headerInner}>
          {/* Logo (Figma: Just the blue cube icon) */}
          <a href="/" className={styles.brand} aria-label="Tech Store Trang chủ">
            <span className={styles.brandLogoIcon}>
              <svg width="34" height="34" viewBox="0 0 28 28" fill="none">
                <path d="M14 2L2 8.5L14 15L26 8.5L14 2Z" fill="#0156FF" />
                <path d="M2 13.5L14 20L26 13.5" stroke="#0156FF" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
                <path d="M2 18.5L14 25L26 18.5" stroke="#0156FF" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </span>
          </a>

          {/* Main Navigation Menu (Single row on Desktop) */}
          <nav className={styles.categories} aria-label="Danh mục sản phẩm">
            {parentCategories.map(cat =>
              parentSlugsWithChildren.includes(cat.slug) ? (
                <div
                  key={cat.slug}
                  className={styles.navCategoryItem}
                  onMouseEnter={() => handleMegaEnter(cat.slug)}
                  onMouseLeave={handleMegaLeave}
                >
                  <a
                    href={`/products?category=${cat.slug}`}
                    className={`${styles.navLink} ${isMegaMenuOpen && activeMegaParent === cat.slug ? styles.navLinkActive : ''}`}
                    onClick={e => {
                      e.preventDefault()
                      handleMegaNavigate(`/products?category=${cat.slug}`)
                    }}
                  >
                    {cat.name}
                  </a>
                </div>
              ) : (
                <a
                  key={cat.slug}
                  href={`/products?category=${cat.slug}`}
                  onClick={e => {
                    e.preventDefault()
                    navigate(`/products?category=${cat.slug}`)
                  }}
                >
                  {cat.name}
                </a>
              )
            )}
            <a
              href="/products"
              onClick={e => {
                e.preventDefault()
                navigate('/products')
              }}
            >
              Tất cả sản phẩm
            </a>
            <a
              href="/"
              className={styles.dealsPillBtn}
              onClick={e => {
                e.preventDefault()
                navigate('/')
              }}
            >
              Trang chủ
            </a>
          </nav>

          {/* Header Action Icons: Search, Cart, Avatar */}
          <div className={styles.headerActions}>
            <form
              key={location.key}
              role="search"
              action="/products"
              className={styles.searchForm}
              onSubmit={event => {
                event.preventDefault()
                const text = String(new FormData(event.currentTarget).get('q') ?? '').trim()
                const params = new URLSearchParams(location.pathname === '/products' ? location.search : '')
                params.delete('page')
                if (text) params.set('q', text)
                else params.delete('q')
                navigate({ pathname: '/products', search: params.toString() })
              }}
            >
              <input
                type="search"
                name="q"
                defaultValue={currentSearch}
                aria-label="Tìm kiếm sản phẩm"
                placeholder={searchFocused ? 'Tìm kiếm sản phẩm...' : 'Tìm kiếm'}
                onFocus={() => setSearchFocused(true)}
                onBlur={() => setSearchFocused(false)}
                className={styles.searchInput}
              />
              <button type="submit" className={styles.searchIconBtn} aria-label="Tìm kiếm">
                <LayoutIcon name="search" />
              </button>
            </form>

            {/* Cart Icon with blue badge and Mini-Cart Dropdown */}
            <div
              className={styles.cartDropdownWrapper}
              onMouseEnter={handleCartEnter}
              onMouseLeave={handleCartLeave}
            >
              <button
                type="button"
                className={styles.cartIconBtn}
                aria-label="Giỏ hàng"
                onClick={() => navigate('/cart')}
              >
                <LayoutIcon name="cart" />
                {cart && cart.totalItems > 0 && <span className={styles.cartBadge}>{cart.totalItems}</span>}
              </button>

              <MinicartFlyout
                isOpen={isCartOpen}
                isAuthenticated={isAuthenticated}
                cart={cart}
                onNavigate={handleCartNavigate}
                onMouseEnter={handleCartEnter}
                onMouseLeave={handleCartLeave}
                onRemoveItem={handleMinicartRemove}
              />
            </div>

            {/* User Profile Avatar */}
            {isAuthenticated && user ? (
              <div className={styles.userSection}>
                <button
                  type="button"
                  className={styles.avatarBtn}
                  onClick={() => {
                    const isStaffOrAdmin = user?.roles.includes('ROLE_ADMIN') || user?.roles.includes('ROLE_STAFF')
                    navigate(isStaffOrAdmin ? '/admin' : '/profile')
                  }}
                  title={user.fullName || 'Tài khoản của tôi'}
                >
                  <span className={styles.userAvatar} style={{ overflow: 'hidden' }}>
                    {user.avatarUrl ? (
                      <img
                        src={user.avatarUrl}
                        alt={user.fullName || 'Avatar'}
                        style={{ width: '100%', height: '100%', objectFit: 'cover', borderRadius: '50%', display: 'block' }}
                      />
                    ) : (
                      user.fullName ? user.fullName.charAt(0).toUpperCase() : 'U'
                    )}
                  </span>
                </button>
                <button
                  type="button"
                  onClick={() => {
                    logout()
                    navigate('/login')
                  }}
                  className={styles.logoutBtn}
                  title="Đăng xuất"
                >
                  Đăng xuất
                </button>
              </div>
            ) : (
              <button
                type="button"
                className={styles.avatarBtn}
                onClick={() => navigate('/login')}
                title="Đăng nhập tài khoản"
              >
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#555" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
                  <circle cx="12" cy="7" r="4" />
                </svg>
              </button>
            )}
          </div>
        </div>

        {/* Mega Menu Dropdown Flyout */}
        <MegaMenuFlyout
          isOpen={isMegaMenuOpen}
          parentSlug={activeMegaParent}
          onNavigate={handleMegaNavigate}
          onMouseEnter={() => handleMegaEnter()}
          onMouseLeave={handleMegaLeave}
        />
      </header>

      {/* Main Content Area */}
      <main className={styles.content}>{children}</main>

      {/* 3. Tech Store Footer (Deep Black #020203) */}
      <footer className={styles.footer}>
        <div className={styles.footerInner}>
          {/* Footer Navigation Columns */}
          <div className={styles.footerColumns}>
            <div className={styles.footerCol}>
              <h3>Thông tin cửa hàng</h3>
              <nav aria-label="Chân trang" className={styles.footerNav}>
                <a href="/" className={styles.footerLink}>Trang chủ</a>
                <a href="/products" className={styles.footerLink}>Tất cả sản phẩm</a>
                <button
                  type="button"
                  className={styles.footerLink}
                  onClick={() => navigate('/orders')}
                >
                  Đơn hàng của tôi
                </button>
                <button
                  type="button"
                  className={styles.footerLink}
                  onClick={() => navigate(isAuthenticated ? '/account' : '/login')}
                >
                  Tài khoản
                </button>
                <a href="/about" className={styles.footerLink}>Về chúng tôi</a>
                <a href="/contact" className={styles.footerLink}>Liên hệ &amp; Hỏi đáp</a>
              </nav>
            </div>

            <div className={styles.footerCol}>
              <h3>Danh mục sản phẩm</h3>
              <a href="/products?category=laptop" className={styles.footerLink}>Laptop chính hãng</a>
              <a href="/products?category=dien-thoai" className={styles.footerLink}>Điện thoại thông minh</a>
              <a href="/products?category=may-tinh-bang" className={styles.footerLink}>Máy tính bảng (Tablet)</a>
              <a href="/products?category=man-hinh" className={styles.footerLink}>Màn hình máy tính</a>
              <a href="/products?category=am-thanh" className={styles.footerLink}>Âm thanh (Tai nghe &amp; Loa)</a>
              <a href="/products?category=phu-kien" className={styles.footerLink}>Phụ kiện (Bàn phím &amp; Chuột)</a>
            </div>

            <div className={styles.footerCol}>
              <h3>Hỗ trợ &amp; Chính sách</h3>
              <a href="/faqs" className={styles.footerLink}>Hỏi đáp thường gặp (FAQ)</a>
              <a href="/products" className={styles.footerLink}>Miễn phí vận chuyển toàn quốc</a>
              <button
                type="button"
                className={styles.footerLink}
                onClick={() => navigate('/cart')}
              >
                Giỏ hàng của bạn
              </button>
              <button
                type="button"
                className={styles.footerLink}
                onClick={() => navigate('/account?tab=wishlist')}
              >
                Sản phẩm yêu thích
              </button>
              <a href="/faqs" className={styles.footerLink}>Thanh toán COD, VNPay &amp; MoMo</a>
              <a href="/faqs" className={styles.footerLink}>Chính sách hủy &amp; hoàn đơn</a>
            </div>

            <div className={styles.footerCol}>
              <h3>Địa chỉ showroom</h3>
              <p className={styles.addressText}>CN Quận 1: 1234 Đường Nguyễn Huệ, Quận 1, TP. HCM</p>
              <p className={styles.addressText}>CN Quận 7: 456 Nguyễn Thị Thập, Quận 7, TP. HCM</p>
              <p className={styles.addressText}>Hotline: (028) 1234 5678</p>
              <p className={styles.addressText}>Mở cửa: 08:30 - 21:00 (Thứ 2 - CN)</p>
              <p className={styles.addressText}>Email: shop@techstore.vn</p>
            </div>
          </div>
        </div>

        {/* Footer Bottom Copyright */}
        <div className={styles.footerBottom}>
          <div className={styles.footerBottomInner}>
            <p>Bản quyền © 2026 Tech Store. Tất cả các quyền được bảo lưu.</p>
          </div>
        </div>
      </footer>
      <ChatWidget />
    </div>
  )
}
