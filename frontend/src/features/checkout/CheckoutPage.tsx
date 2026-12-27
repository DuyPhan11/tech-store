import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { cartApi } from '../../lib/api/cartApi'
import { catalogApi } from '../../lib/api/catalogApi'
import { checkoutApi } from '../../lib/api/checkoutApi'
import { profileApi } from '../../lib/api/profileApi'
import { AddressMapPanel } from '../../components/ui/AddressMapPanel'
import { filterCheckoutCartItems, parseSelectedCartItemIds } from '../cart/cartSelection'
import { resolveBuyNowItem, type BuyNowStateProduct } from './buyNowLookup'
import type { AddressItem } from '../account/accountTypes'
import type { CheckoutRequest, CheckoutResponse } from './checkoutTypes'
import {
  buildPreviewRequest,
  couponErrorMessage,
  couponRejectReason,
  normalizeCouponCode,
  orderDisplayTotal,
  type CouponItemsInput,
} from './couponPreview'
import styles from './CheckoutPage.module.css'
import cartStyles from '../cart/CartPage.module.css'

interface DisplayOrderItem {
  id: string
  cartItemId?: number
  productId: number
  name: string
  image: string
  priceVnd: number
  quantity: number
  sku: string
}

const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })

const PRESET_CITIES = ['Hồ Chí Minh', 'Hà Nội', 'Đà Nẵng', 'Cần Thơ', 'Hải Phòng']

function normalizeCityOption(rawCity?: string | null): string {
  const val = (rawCity || '').trim()
  if (!val) return 'Hồ Chí Minh'
  if (/hồ chí minh|hcm|tp\.?\s*hcm/i.test(val)) return 'Hồ Chí Minh'
  if (/hà nội/i.test(val)) return 'Hà Nội'
  if (/đà nẵng/i.test(val)) return 'Đà Nẵng'
  if (/cần thơ/i.test(val)) return 'Cần Thơ'
  if (/hải phòng/i.test(val)) return 'Hải Phòng'
  return PRESET_CITIES.includes(val) ? val : val
}

export function CheckoutPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const [searchParams] = useSearchParams()
  const { user, isAuthenticated, isLoading: authLoading } = useAuth()

  // Nguồn đặt hàng: CART hoặc BUY_NOW
  const sourceParam = searchParams.get('source')
  const productIdParam = searchParams.get('productId')
  const slugParam = searchParams.get('slug')
  const quantityParam = searchParams.get('quantity')
  const itemsParam = searchParams.get('items')
  const isBuyNow = sourceParam === 'BUY_NOW'

  // Items State
  const [items, setItems] = useState<DisplayOrderItem[]>([])
  const [loadingItems, setLoadingItems] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)

  // Form State
  const [email, setEmail] = useState('')
  const [firstName, setFirstName] = useState('')
  const [lastName, setLastName] = useState('')
  const [phone, setPhone] = useState('')
  const [street, setStreet] = useState('')
  const [city, setCity] = useState('Hồ Chí Minh')
  const [savedAddresses, setSavedAddresses] = useState<AddressItem[]>([])
  const [selectedAddressId, setSelectedAddressId] = useState<string>('manual')
  const [branchId, setBranchId] = useState<number>(1)
  const [shippingMethod, setShippingMethod] = useState<'standard' | 'express'>('standard')
  const [paymentMethod, setPaymentMethod] = useState<'COD' | 'VNPAY' | 'MOMO'>('COD')
  const [note, setNote] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)

  // Mã giảm giá (ADR-024): mã mang từ giỏ hàng được xem trước lại ở đây trước khi hiển thị
  const stateCoupon = normalizeCouponCode((location.state as { couponCode?: string } | null)?.couponCode)
  const [couponInput, setCouponInput] = useState(stateCoupon)
  const [pendingCoupon, setPendingCoupon] = useState(stateCoupon)
  const [appliedCoupon, setAppliedCoupon] = useState<{ code: string; discount: number } | null>(null)
  const [couponMsg, setCouponMsg] = useState('')
  const [couponLoading, setCouponLoading] = useState(false)

  const applySavedAddress = (addr: AddressItem) => {
    if (addr.recipientName) {
      const parts = addr.recipientName.trim().split(/\s+/)
      if (parts.length > 1) {
        setLastName(parts[0])
        setFirstName(parts.slice(1).join(' '))
      } else {
        setLastName('')
        setFirstName(addr.recipientName.trim())
      }
    }
    if (addr.phone) {
      setPhone(addr.phone)
    }
    const fullStreet = [addr.streetAddress, addr.ward, addr.district].filter(Boolean).join(', ')
    setStreet(fullStreet || addr.fullAddress || '')
    setCity(normalizeCityOption(addr.city))
  }

  // Điền thông tin người dùng từ tài khoản đăng nhập
  useEffect(() => {
    if (user) {
      setEmail(user.email || '')
      setPhone(prev => prev || user.phone || '')
      if (user.fullName) {
        const parts = user.fullName.trim().split(' ')
        if (parts.length > 1) {
          setLastName(prev => prev || parts[0])
          setFirstName(prev => prev || parts.slice(1).join(' '))
        } else {
          setFirstName(prev => prev || user.fullName || '')
        }
      }
    }
  }, [user])

  // Tải sổ địa chỉ đã lưu của tài khoản và tự điền địa chỉ mặc định
  useEffect(() => {
    if (!isAuthenticated) {
      setSavedAddresses([])
      setSelectedAddressId('manual')
      return
    }
    let isMounted = true
    profileApi.getAddresses()
      .then(list => {
        if (!isMounted) return
        setSavedAddresses(list)
        if (list.length > 0) {
          const defaultAddr = list.find(a => a.isDefault) ?? list[0]
          setSelectedAddressId(String(defaultAddr.id))
          applySavedAddress(defaultAddr)
        }
      })
      .catch(() => {
        // Không chặn thanh toán nếu không tải được sổ địa chỉ
      })
    return () => {
      isMounted = false
    }
  }, [isAuthenticated])

  // Tải danh sách sản phẩm cần thanh toán
  useEffect(() => {
    let isMounted = true

    async function loadItems() {
      setLoadingItems(true)
      setLoadError(null)

      try {
        if (isBuyNow) {
          // Luồng Mua Ngay (BUY_NOW): ưu tiên state -> slug -> tìm theo productId qua các trang
          const buyNowQty = quantityParam ? Math.max(1, parseInt(quantityParam, 10)) : 1
          const stateProduct = (location.state as { product?: BuyNowStateProduct } | null)?.product
          const resolved = await resolveBuyNowItem({
            stateProduct,
            slugParam,
            productIdParam,
            quantity: buyNowQty,
            fetchBySlug: slug => catalogApi.getProductBySlug(slug),
            fetchCatalogPage: query => catalogApi.getProducts(query),
          })

          if (resolved && isMounted) {
            setItems([resolved])
          } else if (isMounted) {
            setLoadError(
              productIdParam || slugParam
                ? 'Không tìm thấy thông tin sản phẩm để Mua Ngay.'
                : 'Thiếu thông tin sản phẩm Mua Ngay.',
            )
          }
        } else {
          // Luồng Giỏ Hàng (CART)
          if (!isAuthenticated) {
            if (isMounted) setLoadingItems(false)
            return
          }
          const cartData = await cartApi.getCart()
          if (isMounted) {
            const stateIds = (location.state as { selectedCartItemIds?: number[] } | null)?.selectedCartItemIds
            const requestedIds = itemsParam !== null
              ? parseSelectedCartItemIds(itemsParam)
              : Array.isArray(stateIds)
                ? stateIds
                : null
            const targetItems = filterCheckoutCartItems(cartData.items ?? [], requestedIds)
            if (targetItems.length === 0) {
              setItems([])
            } else {
              setItems(targetItems.map(item => ({
                id: String(item.id),
                cartItemId: item.id,
                productId: item.productId,
                name: item.productName,
                image: item.productImage || '',
                priceVnd: item.priceVnd,
                quantity: item.quantity,
                sku: item.productSku,
              })))
            }
          }
        }
      } catch (err: unknown) {
        if (isMounted) {
          setLoadError((err as Error)?.message || 'Không thể tải danh sách sản phẩm thanh toán.')
        }
      } finally {
        if (isMounted) {
          setLoadingItems(false)
        }
      }
    }

    loadItems()

    return () => {
      isMounted = false
    }
  }, [isBuyNow, productIdParam, slugParam, quantityParam, itemsParam, isAuthenticated, location.state])

  // Nguồn hàng gửi kèm khi xem trước mã: đúng source / dòng giỏ hoặc sản phẩm Mua ngay
  const couponItems = (): CouponItemsInput | null => {
    if (items.length === 0) return null
    if (isBuyNow) return { source: 'BUY_NOW', productId: items[0].productId, quantity: items[0].quantity }
    return { source: 'CART', cartItemIds: items.map(i => i.cartItemId!).filter(Boolean) }
  }

  // Mã mang sang từ giỏ hàng: xem trước lại sau khi tải xong danh sách hàng
  useEffect(() => {
    if (loadingItems || !pendingCoupon || items.length === 0) return
    let active = true
    const input: CouponItemsInput = isBuyNow
      ? { source: 'BUY_NOW', productId: items[0].productId, quantity: items[0].quantity }
      : { source: 'CART', cartItemIds: items.map(i => i.cartItemId!).filter(Boolean) }
    checkoutApi.previewCoupon(buildPreviewRequest(pendingCoupon, input))
      .then(res => {
        if (!active) return
        setAppliedCoupon({ code: res.couponCode, discount: res.discountAmount })
        setCouponMsg(`Đã áp dụng mã ${res.couponCode}: giảm ${currency.format(res.discountAmount)}.`)
      })
      .catch(err => {
        if (!active) return
        setAppliedCoupon(null)
        setCouponMsg(couponErrorMessage(err))
      })
      .finally(() => {
        if (active) setPendingCoupon('')
      })
    return () => {
      active = false
    }
  }, [loadingItems, items, pendingCoupon, isBuyNow])

  const handleApplyCoupon = async () => {
    const code = normalizeCouponCode(couponInput)
    const input = couponItems()
    if (!code) {
      setCouponMsg('Vui lòng nhập mã giảm giá.')
      return
    }
    if (!input) return
    setCouponLoading(true)
    try {
      const res = await checkoutApi.previewCoupon(buildPreviewRequest(code, input))
      setAppliedCoupon({ code: res.couponCode, discount: res.discountAmount })
      setCouponMsg(`Đã áp dụng mã ${res.couponCode}: giảm ${currency.format(res.discountAmount)}.`)
    } catch (err: unknown) {
      setAppliedCoupon(null)
      setCouponMsg(couponErrorMessage(err))
    } finally {
      setCouponLoading(false)
    }
  }

  const handleRemoveCoupon = () => {
    setAppliedCoupon(null)
    setCouponInput('')
    setCouponMsg('')
  }

  // Tính toán tiền hàng (số tiền giảm lấy từ server; đơn thật do server tính lại khi đặt)
  const subtotal = items.reduce((sum, item) => sum + item.priceVnd * item.quantity, 0)
  // Miễn phí vận chuyển cho mọi phương thức (kể cả Hỏa tốc) → tổng = đúng số server thu (ADR-024)
  const discount = appliedCoupon?.discount ?? 0
  const grandTotal = orderDisplayTotal(subtotal, discount)

  // Xử lý gửi đơn hàng
  const handleSubmitOrder = async (e: React.FormEvent) => {
    e.preventDefault()
    setSubmitError(null)

    if (!isAuthenticated) {
      navigate(`/login?redirect=${encodeURIComponent(location.pathname + location.search)}`)
      return
    }

    if (items.length === 0) {
      setSubmitError('Không có sản phẩm nào trong đơn hàng để thanh toán.')
      return
    }

    setIsSubmitting(true)

    try {
      const recipientFullName = `${lastName} ${firstName}`.trim() || user?.fullName || 'Khách hàng'
      const fullShippingAddress = `${street}, ${city}`.trim()
      const idempotencyKey = `idemp-${Date.now()}-${Math.random().toString(36).substring(2, 9)}`

      const payload: CheckoutRequest = {
        source: isBuyNow ? 'BUY_NOW' : 'CART',
        selectedCartItemIds: isBuyNow ? undefined : items.map(i => i.cartItemId!).filter(Boolean),
        productId: isBuyNow ? items[0]?.productId : undefined,
        quantity: isBuyNow ? items[0]?.quantity : undefined,
        branchId: branchId,
        paymentMethod,
        couponCode: appliedCoupon?.code ?? null,
        recipientName: recipientFullName,
        recipientPhone: phone.trim(),
        shippingAddress: fullShippingAddress,
        notes: note.trim() || null,
        idempotencyKey,
      }

      if (paymentMethod === 'VNPAY') {
        const vnpay = await checkoutApi.createVnpayPayment(payload)
        window.location.assign(vnpay.paymentUrl)
        return
      }

      if (paymentMethod === 'MOMO') {
        const momo = await checkoutApi.createMomoPayment(payload)
        window.location.assign(momo.payUrl)
        return
      }

      const response: CheckoutResponse = await checkoutApi.checkout(payload)
      if (!isBuyNow) {
        cartApi.getCart()
          .then(updated => window.dispatchEvent(new CustomEvent('techstore:cart-updated', { detail: updated })))
          .catch(() => {})
      }

      navigate('/checkout/success', {
        state: {
          orderCode: response.orderCode,
          customerName: response.recipientName,
          email,
          phone: response.recipientPhone,
          street,
          city,
          paymentMethod: response.paymentMethod,
          paymentStatus: response.paymentStatus,
          shippingMethod,
          grandTotal: response.finalAmount,
          items: response.items,
        },
      })
    } catch (err: unknown) {
      const message = (err as Error)?.message || 'Đã xảy ra lỗi khi tạo đơn hàng. Vui lòng thử lại.'
      if (couponRejectReason(err)) {
        // Mã không còn hợp lệ lúc đặt: đơn CHƯA được tạo; gỡ mã để khách thấy tổng chưa giảm rồi đặt lại
        setAppliedCoupon(null)
        setCouponMsg(message)
        setSubmitError(`Mã giảm giá không áp dụng được: ${message} Đơn hàng chưa được tạo — vui lòng kiểm tra lại tổng tiền rồi đặt hàng lại.`)
      } else {
        setSubmitError(message)
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  if (authLoading || loadingItems) {
    return (
      <div className={styles.checkoutPage}>
        <div style={{ padding: '60px 0', textAlign: 'center', color: '#666' }}>
          <p>Đang chuẩn bị thông tin thanh toán...</p>
        </div>
      </div>
    )
  }

  if (!isAuthenticated) {
    return (
      <div className={styles.checkoutPage}>
        <div className={styles.emptyState}>
          <h2>Vui lòng đăng nhập</h2>
          <p>Bạn cần đăng nhập tài khoản Khách hàng để tiến hành đặt hàng và thanh toán.</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate(`/login?redirect=${encodeURIComponent(location.pathname + location.search)}`)}
          >
            Đăng nhập ngay
          </button>
        </div>
      </div>
    )
  }

  if (loadError) {
    return (
      <div className={styles.checkoutPage}>
        <div className={styles.emptyState}>
          <h2>Không thể tải đơn hàng</h2>
          <p>{loadError}</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate('/products')}
          >
            Quay lại danh sách sản phẩm
          </button>
        </div>
      </div>
    )
  }

  if (items.length === 0) {
    return (
      <div className={styles.checkoutPage}>
        <div className={styles.emptyState}>
          <h2>Chưa có sản phẩm nào để thanh toán</h2>
          <p>Giỏ hàng của bạn đang trống hoặc bạn chưa chọn sản phẩm nào để đặt hàng.</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate('/products')}
          >
            Khám phá sản phẩm ngay
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className={styles.checkoutPage}>
      <nav aria-label="Đường dẫn trang" className={styles.breadcrumb}>
        <a href="/">Trang chủ</a>
        <span className={styles.breadcrumbSeparator} aria-hidden="true">›</span>
        <a href="/cart">Giỏ hàng</a>
        <span className={styles.breadcrumbSeparator} aria-hidden="true">›</span>
        <span className={styles.breadcrumbCurrent}>Thanh toán</span>
      </nav>

      <h1 className={styles.pageTitle}>Thanh toán đơn hàng</h1>

      {submitError && (
        <div className={styles.errorBanner} role="alert">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
            <circle cx="12" cy="12" r="10" />
            <line x1="12" y1="8" x2="12" y2="12" />
            <line x1="12" y1="16" x2="12.01" y2="16" />
          </svg>
          <span>{submitError}</span>
        </div>
      )}

      <form onSubmit={handleSubmitOrder} className={styles.checkoutLayout}>
        {/* Left Form: Shipping & Payment */}
        <div className={styles.formSection}>
          {/* Step 1: Shipping Address & Branch Selection */}
          <section className={styles.stepBlock}>
            <div className={styles.stepHeader}>
              <span className={styles.stepBadge}>1</span>
              <h2>Địa chỉ nhận hàng & Chi nhánh phục vụ</h2>
            </div>

            <div className={styles.fieldGrid}>
              <div className={`${styles.fieldGroup} ${styles.fullWidth}`}>
                <label htmlFor="chk-branch">Chi nhánh xuất hàng và bảo hành <span className={styles.required}>*</span></label>
                <select
                  id="chk-branch"
                  value={branchId}
                  onChange={e => setBranchId(Number(e.target.value))}
                >
                  <option value={1}>Chi nhánh Quận 1 — Showroom 123 Lê Lợi, Quận 1, TP.HCM</option>
                  <option value={2}>Chi nhánh Quận 7 — Showroom 456 Nguyễn Thị Thập, Quận 7, TP.HCM</option>
                </select>
              </div>

              {savedAddresses.length > 0 && (
                <div className={`${styles.fieldGroup} ${styles.fullWidth}`}>
                  <label htmlFor="chk-saved-address">Địa chỉ nhận hàng đã lưu</label>
                  <select
                    id="chk-saved-address"
                    value={selectedAddressId}
                    onChange={e => {
                      const val = e.target.value
                      setSelectedAddressId(val)
                      if (val === 'manual') {
                        setStreet('')
                        return
                      }
                      const found = savedAddresses.find(a => String(a.id) === val)
                      if (found) applySavedAddress(found)
                    }}
                  >
                    {savedAddresses.map(addr => (
                      <option key={addr.id} value={String(addr.id)}>
                        {addr.recipientName} ({addr.phone}) — {addr.fullAddress}
                        {addr.isDefault ? ' (Mặc định)' : ''}
                      </option>
                    ))}
                    <option value="manual">+ Nhập địa chỉ giao hàng mới</option>
                  </select>
                </div>
              )}

              <div className={`${styles.fieldGroup} ${styles.fullWidth}`}>
                <label htmlFor="chk-email">Địa chỉ Email <span className={styles.required}>*</span></label>
                <input
                  id="chk-email"
                  type="email"
                  required
                  value={email}
                  onChange={e => setEmail(e.target.value)}
                  placeholder="name@example.com"
                />
              </div>

              <div className={styles.fieldGroup}>
                <label htmlFor="chk-lastname">Họ & tên đệm <span className={styles.required}>*</span></label>
                <input
                  id="chk-lastname"
                  type="text"
                  required
                  value={lastName}
                  onChange={e => setLastName(e.target.value)}
                  placeholder="Nguyễn"
                />
              </div>

              <div className={styles.fieldGroup}>
                <label htmlFor="chk-firstname">Tên <span className={styles.required}>*</span></label>
                <input
                  id="chk-firstname"
                  type="text"
                  required
                  value={firstName}
                  onChange={e => setFirstName(e.target.value)}
                  placeholder="Văn A"
                />
              </div>

              <div className={`${styles.fieldGroup} ${styles.fullWidth}`}>
                <label htmlFor="chk-phone">Số điện thoại liên hệ <span className={styles.required}>*</span></label>
                <input
                  id="chk-phone"
                  type="tel"
                  required
                  value={phone}
                  onChange={e => setPhone(e.target.value)}
                  placeholder="0901234567"
                />
              </div>

              <div className={`${styles.addressWithMap} ${styles.fullWidth}`}>
                <div className={styles.addressFieldsCol}>
                  <div className={styles.fieldGroup}>
                    <label htmlFor="chk-street">Địa chỉ chi tiết (Số nhà, tên đường, phường/xã) <span className={styles.required}>*</span></label>
                    <input
                      id="chk-street"
                      type="text"
                      required
                      value={street}
                      onChange={e => setStreet(e.target.value)}
                      placeholder="123 Đường Lê Lợi, Phường Bến Nghé"
                    />
                  </div>

                  <div className={styles.fieldGroup}>
                    <label htmlFor="chk-city">Tỉnh / Thành phố <span className={styles.required}>*</span></label>
                    <select id="chk-city" value={city} onChange={e => setCity(e.target.value)}>
                      <option value="Hồ Chí Minh">TP. Hồ Chí Minh</option>
                      <option value="Hà Nội">Hà Nội</option>
                      <option value="Đà Nẵng">Đà Nẵng</option>
                      <option value="Cần Thơ">Cần Thơ</option>
                      <option value="Hải Phòng">Hải Phòng</option>
                      {!PRESET_CITIES.includes(city) && city !== 'Khác' && (
                        <option value={city}>{city}</option>
                      )}
                      <option value="Khác">Tỉnh thành khác</option>
                    </select>
                  </div>

                  <div className={styles.fieldGroup}>
                    <label htmlFor="chk-note">Ghi chú giao hàng (Tùy chọn)</label>
                    <input
                      id="chk-note"
                      type="text"
                      value={note}
                      onChange={e => setNote(e.target.value)}
                      placeholder="Giao giờ hành chính, gọi trước khi đến..."
                    />
                  </div>
                </div>

                <AddressMapPanel
                  gpsLabel="Lấy địa chỉ GPS"
                  height={205}
                  addressQuery={[street, city].filter(Boolean).join(', ')}
                  onResolved={detected => {
                    if (savedAddresses.length > 0) setSelectedAddressId('manual')
                    if (detected.fullStreet) setStreet(detected.fullStreet)
                    if (detected.city) setCity(normalizeCityOption(detected.city))
                  }}
                />
              </div>
            </div>
          </section>

          {/* Step 2: Shipping Methods */}
          <section className={styles.stepBlock}>
            <div className={styles.stepHeader}>
              <span className={styles.stepBadge}>2</span>
              <h2>Phương thức vận chuyển</h2>
            </div>

            <div className={styles.radioGroup}>
              <label className={`${styles.radioCard} ${shippingMethod === 'standard' ? styles.activeRadio : ''}`}>
                <input
                  type="radio"
                  name="shipping"
                  value="standard"
                  checked={shippingMethod === 'standard'}
                  onChange={() => setShippingMethod('standard')}
                />
                <div className={styles.radioLabel}>
                  <strong>Giao hàng Tiêu chuẩn</strong>
                  <span>Giao trong 2-3 ngày làm việc • Miễn phí vận chuyển</span>
                </div>
                <div className={styles.radioPrice}>Miễn phí</div>
              </label>

              <label className={`${styles.radioCard} ${shippingMethod === 'express' ? styles.activeRadio : ''}`}>
                <input
                  type="radio"
                  name="shipping"
                  value="express"
                  checked={shippingMethod === 'express'}
                  onChange={() => setShippingMethod('express')}
                />
                <div className={styles.radioLabel}>
                  <strong>Giao hàng Hỏa tốc 24H</strong>
                  <span>Nhận hàng ngay trong ngày hoặc ngày hôm sau • Miễn phí vận chuyển</span>
                </div>
                <div className={styles.radioPrice}>Miễn phí</div>
              </label>
            </div>
          </section>

          {/* Step 3: Payment Method */}
          <section className={styles.stepBlock}>
            <div className={styles.stepHeader}>
              <span className={styles.stepBadge}>3</span>
              <h2>Phương thức thanh toán</h2>
            </div>

            <div className={styles.radioGroup}>
              <label className={`${styles.radioCard} ${paymentMethod === 'COD' ? styles.activeRadio : ''}`}>
                <input
                  type="radio"
                  name="payment"
                  value="COD"
                  checked={paymentMethod === 'COD'}
                  onChange={() => setPaymentMethod('COD')}
                />
                <div className={styles.radioLabel}>
                  <strong>Thanh toán tiền mặt khi nhận hàng (COD)</strong>
                  <span>Thanh toán trực tiếp cho nhân viên giao vận khi kiểm tra và nhận hàng</span>
                </div>
              </label>

              <label className={`${styles.radioCard} ${paymentMethod === 'VNPAY' ? styles.activeRadio : ''}`}>
                <input
                  type="radio"
                  name="payment"
                  value="VNPAY"
                  checked={paymentMethod === 'VNPAY'}
                  onChange={() => setPaymentMethod('VNPAY')}
                />
                <div className={styles.radioLabel}>
                  <strong>Thanh toán qua VNPay Sandbox (ATM / QR / Thẻ quốc tế)</strong>
                  <span>Chuyển hướng đến cổng thanh toán VNPay Sandbox để xác thực giao dịch an toàn</span>
                </div>
              </label>

              <label className={`${styles.radioCard} ${paymentMethod === 'MOMO' ? styles.activeRadio : ''}`}>
                <input
                  type="radio"
                  name="payment"
                  value="MOMO"
                  checked={paymentMethod === 'MOMO'}
                  onChange={() => setPaymentMethod('MOMO')}
                />
                <div className={styles.radioLabel}>
                  <strong>Thanh toán qua Ví MoMo Sandbox (QR / ATM / Thẻ quốc tế)</strong>
                  <span>Chuyển hướng đến cổng thanh toán Ví MoMo Sandbox để xác thực giao dịch</span>
                </div>
              </label>
            </div>
          </section>
        </div>

        {/* Right Summary Section */}
        <aside className={styles.summarySection}>
          <div className={styles.summaryCard}>
            <h2 className={styles.summaryTitle}>Đơn hàng ({items.length} sản phẩm)</h2>

            <div className={styles.itemList}>
              {items.map(item => (
                <div key={item.id} className={styles.itemRow}>
                  <img src={item.image} alt={item.name} className={styles.itemThumb} />
                  <div className={styles.itemInfo}>
                    <p className={styles.itemName} title={item.name}>{item.name}</p>
                    <div className={styles.itemMeta}>
                      <span>Số lượng: {item.quantity}</span>
                      <strong className={styles.itemPrice}>{currency.format(item.priceVnd)}</strong>
                    </div>
                  </div>
                </div>
              ))}
            </div>

            <div className={styles.divider} />

            {/* Mã giảm giá — tái dùng style ô coupon của CartPage; không lồng <form> trong form đặt hàng */}
            <div className={cartStyles.couponForm}>
              <div className={cartStyles.couponInputGroup}>
                <input
                  type="text"
                  placeholder="Nhập mã giảm giá"
                  aria-label="Mã giảm giá"
                  value={couponInput}
                  onChange={e => setCouponInput(e.target.value)}
                  onKeyDown={e => {
                    if (e.key === 'Enter') {
                      e.preventDefault()
                      void handleApplyCoupon()
                    }
                  }}
                  disabled={couponLoading || isSubmitting}
                />
                <button
                  type="button"
                  className={cartStyles.couponBtn}
                  onClick={() => void handleApplyCoupon()}
                  disabled={couponLoading || isSubmitting}
                >
                  {couponLoading ? 'Đang kiểm tra...' : 'Áp dụng'}
                </button>
              </div>
              {couponMsg && <p className={cartStyles.couponNotice} role="status">{couponMsg}</p>}
              {appliedCoupon && (
                <button type="button" className={cartStyles.couponBtn} onClick={handleRemoveCoupon} disabled={isSubmitting}>
                  Bỏ mã {appliedCoupon.code}
                </button>
              )}
            </div>

            <div className={styles.divider} />

            <div className={styles.summaryDetails}>
              <div className={styles.summaryRow}>
                <span>Tạm tính</span>
                <strong>{currency.format(subtotal)}</strong>
              </div>
              {appliedCoupon && discount > 0 && (
                <div className={`${styles.summaryRow} ${cartStyles.discountRow}`}>
                  <span>Giảm giá (mã {appliedCoupon.code})</span>
                  <span>-{currency.format(discount)}</span>
                </div>
              )}
              <div className={styles.summaryRow}>
                <span>Phí vận chuyển</span>
                <span>Miễn phí</span>
              </div>
              <div className={styles.divider} />
              <div className={`${styles.summaryRow} ${styles.grandTotalRow}`}>
                <span>Tổng cộng thanh toán</span>
                <strong className={styles.grandPrice}>{currency.format(grandTotal)}</strong>
              </div>
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className={styles.placeOrderBtn}
            >
              {isSubmitting ? 'Đang xử lý đơn hàng...' : 'Đặt hàng ngay'}
            </button>
          </div>
        </aside>
      </form>
    </div>
  )
}
