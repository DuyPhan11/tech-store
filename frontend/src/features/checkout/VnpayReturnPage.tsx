import { useEffect, useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { useAuth } from '../auth/AuthContext'
import { cartApi } from '../../lib/api/cartApi'
import { checkoutApi } from '../../lib/api/checkoutApi'
import styles from './CheckoutSuccessPage.module.css'

export function VnpayReturnPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { user, isAuthenticated, isLoading: authLoading } = useAuth()

  const [error, setError] = useState<string | null>(null)
  const [isProcessing, setIsProcessing] = useState(true)
  const confirmedRef = useRef(false)

  useEffect(() => {
    if (authLoading) return

    if (!isAuthenticated) {
      setIsProcessing(false)
      setError('Phiên đăng nhập đã hết hạn hoặc chưa đăng nhập. Vui lòng đăng nhập lại để hoàn tất xác thực.')
      return
    }

    if (confirmedRef.current) return
    confirmedRef.current = true

    const params: Record<string, string> = {}
    searchParams.forEach((value, key) => {
      params[key] = value
    })

    if (!params.vnp_TxnRef || !params.vnp_SecureHash) {
      setIsProcessing(false)
      setError('Thiếu thông tin xác thực giao dịch từ VNPay.')
      return
    }

    checkoutApi
      .confirmVnpayPayment(params)
      .then((response) => {
        cartApi.getCart()
          .then(updated => window.dispatchEvent(new CustomEvent('techstore:cart-updated', { detail: updated })))
          .catch(() => {})
        navigate('/checkout/success', {
          replace: true,
          state: {
            orderCode: response.orderCode,
            customerName: response.recipientName,
            email: user?.email,
            phone: response.recipientPhone,
            paymentMethod: response.paymentMethod,
            paymentStatus: response.paymentStatus,
            grandTotal: response.finalAmount,
            items: response.items,
          },
        })
      })
      .catch((err: unknown) => {
        setIsProcessing(false)
        setError((err as Error)?.message || 'Thanh toán VNPay không thành công hoặc đã bị hủy.')
      })
  }, [authLoading, isAuthenticated, user?.email, searchParams, navigate])

  if (isProcessing) {
    return (
      <div className={styles.successPage}>
        <div className={styles.successCard}>
          <h1 className={styles.title}>Đang xác thực thanh toán VNPay...</h1>
          <p className={styles.subtitle}>
            Vui lòng không đóng trình duyệt trong khi hệ thống xác nhận giao dịch của bạn.
          </p>
        </div>
      </div>
    )
  }

  return (
    <div className={styles.successPage}>
      <div className={styles.successCard}>
        <h1 className={styles.title}>Thanh toán VNPay chưa hoàn tất</h1>
        <p className={styles.subtitle}>{error}</p>
        <p className={styles.statusNotice}>
          Đơn hàng chưa được tạo và tồn kho của bạn không bị ảnh hưởng. Bạn có thể quay lại giỏ hàng hoặc thử thanh toán lại.
        </p>
        <div className={styles.actionButtons}>
          <Button
            variant="primary"
            className={styles.pillPrimaryBtn}
            onClick={() => navigate('/checkout')}
          >
            Thử thanh toán lại
          </Button>
          <Button
            variant="outline"
            className={styles.pillOutlineBtn}
            onClick={() => navigate('/cart')}
          >
            Quay lại giỏ hàng
          </Button>
        </div>
      </div>
    </div>
  )
}
