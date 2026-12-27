import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { ConfirmDialog, type PendingConfirm } from '../../components/ui/ConfirmDialog'
import { cartApi } from '../../lib/api/cartApi'
import { checkoutApi } from '../../lib/api/checkoutApi'
import { buildPreviewRequest, couponErrorMessage, normalizeCouponCode, orderDisplayTotal } from '../checkout/couponPreview'
import { reconcileSelectedIds, selectedCartSubtotal } from './cartSelection'
import type { CartResponse } from './cartTypes'
import styles from './CartPage.module.css'

const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })

export function CartPage() {
  const navigate = useNavigate()
  const [cart, setCart] = useState<CartResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [actionLoading, setActionLoading] = useState(false)
  const [confirmState, setConfirmState] = useState<PendingConfirm | null>(null)

  const [couponCode, setCouponCode] = useState('')
  const [appliedCode, setAppliedCode] = useState<string | null>(null)
  const [discount, setDiscount] = useState(0)
  const [couponMsg, setCouponMsg] = useState('')
  const [couponLoading, setCouponLoading] = useState(false)
  const [couponOpen, setCouponOpen] = useState(true)
  const [selectedIds, setSelectedIds] = useState<number[]>([])
  const selectionInitializedRef = useRef(false)

  const syncCartBadge = (updated: CartResponse) => {
    window.dispatchEvent(new CustomEvent('techstore:cart-updated', { detail: updated }))
  }

  const loadCart = async () => {
    try {
      setLoading(true)
      setError(null)
      const data = await cartApi.getCart()
      setCart(data)
      setSelectedIds(prev => {
        const next = reconcileSelectedIds(prev, data.items ?? [], selectionInitializedRef.current)
        selectionInitializedRef.current = true
        return next
      })
    } catch (err: unknown) {
      if (err && typeof err === 'object' && 'status' in err && (err as { status: number }).status === 401) {
        setError('UNAUTHORIZED')
      } else {
        setError((err as Error)?.message || 'Không thể tải giỏ hàng từ máy chủ.')
      }
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadCart()
  }, [])

  const items = cart?.items ?? []
  const selectedSet = new Set(selectedIds)
  const selectedItems = items.filter(i => selectedSet.has(i.id))
  const allSelected = items.length > 0 && selectedItems.length === items.length
  const someSelected = selectedItems.length > 0 && !allSelected
  const subtotal = selectedCartSubtotal(items, selectedIds)
  // Miễn phí vận chuyển, thuế/VAT đã gồm trong giá → tổng = đúng số server thu (ADR-024)
  const grandTotal = orderDisplayTotal(subtotal, selectedIds.length > 0 ? discount : 0)

  const handleQuantityChange = async (itemId: number, delta: number) => {
    const currentItem = items.find(i => i.id === itemId)
    if (!currentItem || actionLoading) return
    const newQty = currentItem.quantity + delta
    if (newQty < 1) return

    try {
      setActionLoading(true)
      const updated = await cartApi.updateQuantity(itemId, newQty)
      setCart(updated)
      syncCartBadge(updated)
      const nextSelected = reconcileSelectedIds(selectedIds, updated.items ?? [], true)
      setSelectedIds(nextSelected)
      await revalidateCoupon(updated, nextSelected)
    } catch (err: unknown) {
      alert((err as Error)?.message || 'Lỗi khi cập nhật số lượng sản phẩm')
    } finally {
      setActionLoading(false)
    }
  }

  const handleRemove = (itemId: number, productName?: string) => {
    if (actionLoading) return
    setConfirmState({
      title: 'Xác nhận xóa sản phẩm',
      message: productName
        ? `Bạn có chắc chắn muốn xóa "${productName}" khỏi giỏ hàng không?`
        : 'Bạn có chắc chắn muốn xóa sản phẩm này khỏi giỏ hàng không?',
      confirmLabel: 'Xóa',
      tone: 'danger',
      onConfirm: async () => {
        try {
          setActionLoading(true)
          const updated = await cartApi.removeItem(itemId)
          setCart(updated)
          syncCartBadge(updated)
          const nextSelected = reconcileSelectedIds(selectedIds, updated.items ?? [], true)
          setSelectedIds(nextSelected)
          await revalidateCoupon(updated, nextSelected)
        } catch (err: unknown) {
          alert((err as Error)?.message || 'Lỗi khi xóa sản phẩm khỏi giỏ hàng')
        } finally {
          setActionLoading(false)
          setConfirmState(null)
        }
      },
    })
  }

  const handleClearCart = () => {
    if (actionLoading) return
    setConfirmState({
      title: 'Xác nhận xóa toàn bộ giỏ hàng',
      message: 'Bạn có chắc chắn muốn xóa toàn bộ sản phẩm trong giỏ hàng không?',
      confirmLabel: 'Xóa giỏ hàng',
      tone: 'danger',
      onConfirm: async () => {
        try {
          setActionLoading(true)
          const updated = await cartApi.clearCart()
          setCart(updated)
          syncCartBadge(updated)
          setSelectedIds([])
          await revalidateCoupon(updated, [])
        } catch (err: unknown) {
          alert((err as Error)?.message || 'Lỗi khi xóa toàn bộ giỏ hàng')
        } finally {
          setActionLoading(false)
          setConfirmState(null)
        }
      },
    })
  }

  // Xem trước mã ở server với đúng các dòng giỏ đã chọn — ADR-024
  const previewFor = async (code: string, targetIds: number[]) => {
    if (targetIds.length === 0) {
      setAppliedCode(null)
      setDiscount(0)
      return
    }
    try {
      const res = await checkoutApi.previewCoupon(buildPreviewRequest(code, { source: 'CART', cartItemIds: targetIds }))
      setAppliedCode(res.couponCode)
      setDiscount(res.discountAmount)
      setCouponMsg(`Đã áp dụng mã ${res.couponCode}: giảm ${currency.format(res.discountAmount)}.`)
    } catch (err: unknown) {
      setAppliedCode(null)
      setDiscount(0)
      setCouponMsg(couponErrorMessage(err))
    }
  }

  const handleApplyCoupon = async (e: React.FormEvent) => {
    e.preventDefault()
    const code = normalizeCouponCode(couponCode)
    if (!code) {
      setCouponMsg('Vui lòng nhập mã giảm giá.')
      return
    }
    if (selectedIds.length === 0) {
      setCouponMsg('Vui lòng chọn ít nhất 1 sản phẩm trước khi áp dụng mã giảm giá.')
      return
    }
    setCouponLoading(true)
    await previewFor(code, selectedIds)
    setCouponLoading(false)
  }

  const handleRemoveCoupon = () => {
    setAppliedCode(null)
    setDiscount(0)
    setCouponCode('')
    setCouponMsg('')
  }

  // Giỏ thay đổi hoặc đổi món đã chọn khi đang có mã → kiểm tra lại; không còn hợp lệ thì bỏ mã và báo
  const revalidateCoupon = async (updated: CartResponse, targetIds: number[]) => {
    if (!appliedCode) return
    if (updated.items.length === 0 || targetIds.length === 0) {
      setAppliedCode(null)
      setDiscount(0)
      if (updated.items.length === 0) {
        setCouponCode('')
        setCouponMsg('')
      } else {
        setCouponMsg('Vui lòng chọn sản phẩm để áp dụng mã giảm giá.')
      }
      return
    }
    await previewFor(appliedCode, targetIds)
  }

  const updateSelection = (nextIds: number[]) => {
    setSelectedIds(nextIds)
    if (cart && appliedCode) {
      void revalidateCoupon(cart, nextIds)
    }
  }

  const toggleSelectAll = () => {
    updateSelection(allSelected ? [] : items.map(i => i.id))
  }

  const toggleSelectItem = (itemId: number) => {
    const next = selectedSet.has(itemId)
      ? selectedIds.filter(id => id !== itemId)
      : [...selectedIds, itemId]
    updateSelection(next)
  }

  const goToCheckout = () => {
    if (selectedIds.length === 0) return
    const params = new URLSearchParams()
    params.set('items', selectedIds.join(','))
    navigate(`/checkout?${params.toString()}`, {
      state: {
        selectedCartItemIds: selectedIds,
        ...(appliedCode ? { couponCode: appliedCode } : {}),
      },
    })
  }

  return (
    <div className={styles.cartPage}>
      <nav aria-label="Đường dẫn trang" className={styles.breadcrumb}>
        <a href="/">Trang chủ</a>
        <span className={styles.breadcrumbSeparator} aria-hidden="true">›</span>
        <span className={styles.breadcrumbCurrent}>Giỏ hàng</span>
      </nav>

      <h1 className={styles.pageTitle}>Giỏ hàng của bạn</h1>

      {loading ? (
        <div style={{ padding: '60px 0', textAlign: 'center', color: '#666' }}>
          <p>Đang tải dữ liệu giỏ hàng...</p>
        </div>
      ) : error === 'UNAUTHORIZED' ? (
        <div className={styles.emptyCartCard}>
          <div className={styles.emptyIcon}>
            <svg width="64" height="64" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
              <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
              <circle cx="12" cy="7" r="4" />
            </svg>
          </div>
          <h2>Vui lòng đăng nhập</h2>
          <p>Bạn cần đăng nhập tài khoản Khách hàng để xem và quản lý giỏ hàng của mình.</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate('/login?redirect=/cart')}
          >
            Đăng nhập ngay
          </button>
        </div>
      ) : error ? (
        <div className={styles.emptyCartCard}>
          <h2>Không thể tải giỏ hàng</h2>
          <p>{error}</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => loadCart()}
          >
            Thử lại
          </button>
        </div>
      ) : items.length === 0 ? (
        <div className={styles.emptyCartCard}>
          <div className={styles.emptyIcon}>
            <svg width="64" height="64" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
              <circle cx="9" cy="21" r="1" />
              <circle cx="20" cy="21" r="1" />
              <path d="M1 1h4l2.68 13.39a2 2 0 0 0 2 1.61h9.72a2 2 0 0 0 2-1.61L23 6H6" />
            </svg>
          </div>
          <h2>Giỏ hàng của bạn đang trống</h2>
          <p>Bạn chưa thêm sản phẩm công nghệ nào vào giỏ hàng.</p>
          <button
            type="button"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate('/products')}
          >
            Khám phá sản phẩm ngay
          </button>
        </div>
      ) : (
        <div className={styles.cartLayout}>
          {/* Left Column: Items Table (Clean, borderless container matching Figma) */}
          <div className={styles.itemsSection}>
            <table className={styles.itemsTable}>
              <thead>
                <tr>
                  <th className={styles.thCheck}>
                    <input
                      type="checkbox"
                      className={styles.cartCheckbox}
                      checked={allSelected}
                      ref={el => {
                        if (el) el.indeterminate = someSelected
                      }}
                      onChange={toggleSelectAll}
                      aria-label="Chọn tất cả sản phẩm trong giỏ"
                      title={allSelected ? 'Bỏ chọn tất cả' : 'Chọn tất cả'}
                    />
                  </th>
                  <th className={styles.thItem}>Sản phẩm ({items.length})</th>
                  <th className={styles.thPrice}>Giá</th>
                  <th className={styles.thQty}>Số lượng</th>
                  <th className={styles.thSub}>Thành tiền</th>
                  <th className={styles.thAction}></th>
                </tr>
              </thead>
              <tbody>
                {items.map(item => (
                  <tr
                    key={item.id}
                    className={`${styles.itemRow} ${!selectedSet.has(item.id) ? styles.itemRowUnchecked : ''}`}
                  >
                    <td className={styles.tdCheck}>
                      <input
                        type="checkbox"
                        className={styles.cartCheckbox}
                        checked={selectedSet.has(item.id)}
                        onChange={() => toggleSelectItem(item.id)}
                        aria-label={`Chọn ${item.productName} để thanh toán`}
                      />
                    </td>
                    <td className={styles.tdItem}>
                      <img
                        src={item.productImage || 'https://images.unsplash.com/photo-1587831990711-23ca6441447b?w=200&auto=format&fit=crop&q=60'}
                        alt={item.productName}
                        className={styles.thumb}
                      />
                      <div className={styles.itemMeta}>
                        <a
                          href={item.productSlug ? `/products/${item.productSlug}` : '/products'}
                          className={styles.itemName}
                          style={{ textDecoration: 'none', color: 'inherit' }}
                        >
                          {item.productName}
                        </a>
                        {item.productSku && (
                          <small style={{ color: '#888', display: 'block', marginTop: '4px' }}>
                            SKU: {item.productSku}
                          </small>
                        )}
                      </div>
                    </td>
                    <td className={styles.tdPrice}>
                      <strong>{currency.format(item.priceVnd)}</strong>
                    </td>
                    <td className={styles.tdQty}>
                      <div className={styles.qtyBox}>
                        <span className={styles.qtyValue}>{item.quantity}</span>
                        <div className={styles.qtyArrows}>
                          <button
                            type="button"
                            onClick={() => handleQuantityChange(item.id, 1)}
                            disabled={actionLoading}
                            aria-label="Tăng số lượng"
                          >
                            ▲
                          </button>
                          <button
                            type="button"
                            onClick={() => handleQuantityChange(item.id, -1)}
                            disabled={item.quantity <= 1 || actionLoading}
                            aria-label="Giảm số lượng"
                          >
                            ▼
                          </button>
                        </div>
                      </div>
                    </td>
                    <td className={styles.tdSub}>
                      <strong>{currency.format(item.subtotalVnd)}</strong>
                    </td>
                    <td className={styles.tdAction}>
                      <div className={styles.itemActionIcons}>
                        <button
                          type="button"
                          onClick={() => handleRemove(item.id, item.productName)}
                          disabled={actionLoading}
                          className={styles.circleIconBtn}
                          aria-label="Xóa sản phẩm"
                          title="Xóa sản phẩm"
                        >
                          ×
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>

            {/* Bottom 3 Pill Action Buttons matching Figma */}
            <div className={styles.tableFooterActions}>
              <div className={styles.footerLeftActions}>
                <button
                  type="button"
                  className={styles.continueShoppingBtn}
                  onClick={() => navigate('/products')}
                >
                  Tiếp tục mua hàng
                </button>
                <button
                  type="button"
                  className={styles.clearCartBtn}
                  onClick={handleClearCart}
                  disabled={actionLoading}
                >
                  Xóa giỏ hàng
                </button>
              </div>

              <button
                type="button"
                className={styles.updateCartBtn}
                onClick={loadCart}
                disabled={actionLoading}
              >
                Cập nhật giỏ hàng
              </button>
            </div>
          </div>

          {/* Right Column: Summary Panel */}
          <div className={styles.summarySection}>
            <h2 className={styles.summaryTitle}>Tóm tắt đơn hàng</h2>

            {/* Accordion: Apply Discount Code */}
            <div className={styles.accordionGroup}>
              <button
                type="button"
                className={styles.accordionHeader}
                onClick={() => setCouponOpen(prev => !prev)}
              >
                <span>Áp dụng mã giảm giá</span>
                <span className={styles.chevronIcon}>{couponOpen ? '▴' : '▾'}</span>
              </button>
              {couponOpen && (
                <form onSubmit={handleApplyCoupon} className={styles.couponForm}>
                  <div className={styles.couponInputGroup}>
                    <input
                      type="text"
                      placeholder="Nhập mã giảm giá"
                      aria-label="Mã giảm giá"
                      value={couponCode}
                      onChange={e => setCouponCode(e.target.value)}
                      disabled={couponLoading}
                    />
                    <button type="submit" className={styles.couponBtn} disabled={couponLoading || selectedItems.length === 0}>
                      {couponLoading ? 'Đang kiểm tra...' : 'Áp dụng'}
                    </button>
                  </div>
                  {couponMsg && <p className={styles.couponNotice} role="status">{couponMsg}</p>}
                  {appliedCode && (
                    <button type="button" className={styles.couponBtn} onClick={handleRemoveCoupon}>
                      Bỏ mã {appliedCode}
                    </button>
                  )}
                </form>
              )}
            </div>

            <div className={styles.summaryDivider} />

            {/* Summary Price Breakdown */}
            <div className={styles.summaryRows}>
              <div className={styles.summaryRow}>
                <span>Tạm tính ({selectedItems.length} sản phẩm)</span>
                <strong>{currency.format(subtotal)}</strong>
              </div>

              {discount > 0 && selectedItems.length > 0 && (
                <div className={`${styles.summaryRow} ${styles.discountRow}`}>
                  <span>Giảm giá{appliedCode ? ` (mã ${appliedCode})` : ''}</span>
                  <span>-{currency.format(discount)}</span>
                </div>
              )}

              <div className={styles.summaryRowCol}>
                <div className={styles.summaryRow}>
                  <span>Phí vận chuyển</span>
                  <strong>Miễn phí</strong>
                </div>
                <small className={styles.shippingNotice}>
                  (Tech Store miễn phí vận chuyển cho mọi đơn hàng, kể cả giao Hỏa tốc.)
                </small>
              </div>

              <div className={styles.summaryRow}>
                <span>Thuế</span>
                <strong>Đã bao gồm trong giá</strong>
              </div>

              <div className={styles.summaryRow}>
                <span>VAT (10%)</span>
                <strong>Đã bao gồm trong giá</strong>
              </div>

              <div className={`${styles.summaryRow} ${styles.totalRow}`}>
                <span>Tổng thanh toán</span>
                <strong className={styles.totalPrice}>{currency.format(grandTotal)}</strong>
              </div>
            </div>

            {/* Call-To-Action Pill Button */}
            <div className={styles.ctaButtonGroup}>
              <button
                type="button"
                className={styles.proceedCheckoutBtn}
                onClick={goToCheckout}
                disabled={selectedItems.length === 0}
              >
                {selectedItems.length > 0
                  ? `Tiến hành thanh toán (${selectedItems.length})`
                  : 'Tiến hành thanh toán'}
              </button>
              {selectedItems.length === 0 && (
                <p className={styles.selectHint}>
                  Vui lòng chọn ít nhất 1 sản phẩm để thanh toán.
                </p>
              )}
            </div>

            {/* Supported Payment Methods Info */}
            <div className={styles.zipBanner}>
              <span className={styles.zipTag} style={{ background: '#0156FF', color: '#fff' }}>✓</span>
              <span>Hỗ trợ thanh toán COD, VNPay và Ví MoMo</span>
            </div>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={Boolean(confirmState)}
        title={confirmState?.title ?? ''}
        message={confirmState?.message ?? ''}
        confirmLabel={confirmState?.confirmLabel}
        tone={confirmState?.tone}
        onConfirm={() => confirmState?.onConfirm()}
        onCancel={() => setConfirmState(null)}
      />
    </div>
  )
}
