import type { OrderResponse } from '../orders/orderTypes'
import type { ReviewResponse } from '../reviews/reviewTypes'

export interface PendingReviewItem {
  orderId: number
  orderCode: string
  completedAt: string
  productId: number
  productName: string
  productSlug?: string | null
  productSku: string
  productImage?: string | null
}

function reviewKey(orderId: number, productId: number): string {
  return `${orderId}:${productId}`
}

export function isOrderItemReviewed(
  orderId: number,
  productId: number,
  reviews: readonly ReviewResponse[],
): boolean {
  return reviews.some(r => r.orderId === orderId && r.productId === productId)
}

/**
 * Trích xuất các sản phẩm thuộc đơn COMPLETED mà khách hàng chưa từng đánh giá.
 * Mỗi cặp (orderId, productId) chỉ xuất hiện tối đa một lần, giữ thứ tự đơn mới nhất trước.
 */
export function extractPendingReviewItems(
  orders: readonly OrderResponse[],
  reviews: readonly ReviewResponse[],
): PendingReviewItem[] {
  const reviewedKeys = new Set<string>(reviews.map(r => reviewKey(r.orderId, r.productId)))
  const seenPending = new Set<string>()
  const pending: PendingReviewItem[] = []

  for (const order of orders) {
    if (order.status !== 'COMPLETED' || !order.items) continue
    for (const item of order.items) {
      if (!item.productId) continue
      const key = reviewKey(order.id, item.productId)
      if (reviewedKeys.has(key) || seenPending.has(key)) continue
      seenPending.add(key)
      pending.push({
        orderId: order.id,
        orderCode: order.orderCode,
        completedAt: order.updatedAt || order.createdAt,
        productId: item.productId,
        productName: item.productName,
        productSlug: item.productSlug,
        productSku: item.productSku,
        productImage: item.productImage,
      })
    }
  }

  return pending
}
