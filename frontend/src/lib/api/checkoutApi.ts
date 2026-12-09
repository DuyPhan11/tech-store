import { apiFetch } from './apiClient'
import type {
  CheckoutRequest,
  CheckoutResponse,
  CouponPreviewRequest,
  CouponPreviewResponse,
  MomoCreateResponse,
  VnpayCreateResponse,
} from '../../features/checkout/checkoutTypes'

export const checkoutApi = {
  /**
   * Đặt hàng và thanh toán (yêu cầu đăng nhập ROLE_CUSTOMER)
   */
  checkout(request: CheckoutRequest): Promise<CheckoutResponse> {
    const headers: Record<string, string> = {}
    if (request.idempotencyKey) {
      headers['Idempotency-Key'] = request.idempotencyKey
    }

    return apiFetch<CheckoutResponse>('/checkout', {
      method: 'POST',
      headers,
      body: JSON.stringify(request),
    })
  },

  /**
   * Xem trước mã giảm giá (ROLE_CUSTOMER; ADR-022). Không tiêu lượt.
   * Lỗi mã → ApiError 400 với errors.reason. Chưa nối vào CartPage/CheckoutPage (FS16).
   */
  previewCoupon(request: CouponPreviewRequest): Promise<CouponPreviewResponse> {
    return apiFetch<CouponPreviewResponse>('/checkout/coupon-preview', {
      method: 'POST',
      body: JSON.stringify(request),
    })
  },

  /**
   * Khởi tạo phiên thanh toán VNPay Sandbox (ROLE_CUSTOMER).
   * Trả về URL redirect sang cổng thanh toán VNPay; chưa trừ kho/tạo đơn.
   */
  createVnpayPayment(request: CheckoutRequest): Promise<VnpayCreateResponse> {
    return apiFetch<VnpayCreateResponse>('/payments/vnpay/create', {
      method: 'POST',
      body: JSON.stringify(request),
    })
  },

  /**
   * Xác thực tham số VNPay trả về trên return URL và hoàn tất tạo đơn PAID.
   */
  confirmVnpayPayment(params: Record<string, string>): Promise<CheckoutResponse> {
    return apiFetch<CheckoutResponse>('/payments/vnpay/confirm', {
      method: 'POST',
      body: JSON.stringify(params),
    })
  },

  /**
   * Khởi tạo phiên thanh toán MoMo Sandbox (ROLE_CUSTOMER).
   * Trả về payUrl redirect sang cổng thanh toán MoMo; chưa trừ kho/tạo đơn.
   */
  createMomoPayment(request: CheckoutRequest): Promise<MomoCreateResponse> {
    return apiFetch<MomoCreateResponse>('/payments/momo/create', {
      method: 'POST',
      body: JSON.stringify(request),
    })
  },

  /**
   * Xác thực tham số MoMo trả về trên redirect URL và hoàn tất tạo đơn PAID.
   */
  confirmMomoPayment(params: Record<string, string>): Promise<CheckoutResponse> {
    return apiFetch<CheckoutResponse>('/payments/momo/confirm', {
      method: 'POST',
      body: JSON.stringify(params),
    })
  },
}
