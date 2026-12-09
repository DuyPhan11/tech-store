export interface WishlistItemResponse {
  id: number
  productId: number
  productName: string
  productSlug: string
  productSku: string
  productImage: string | null
  brandName: string | null
  priceVnd: number
  inStock: boolean
  createdAt: string
}
