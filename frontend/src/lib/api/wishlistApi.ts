import { apiFetch } from './apiClient'
import type { WishlistItemResponse } from '../../features/wishlist/wishlistTypes'

export const wishlistApi = {
  getWishlist(): Promise<WishlistItemResponse[]> {
    return apiFetch<WishlistItemResponse[]>('/wishlist')
  },

  getWishlistIds(): Promise<number[]> {
    return apiFetch<number[]>('/wishlist/ids')
  },

  addToWishlist(productId: number): Promise<WishlistItemResponse> {
    return apiFetch<WishlistItemResponse>(`/wishlist/${productId}`, {
      method: 'POST',
    })
  },

  removeFromWishlist(productId: number): Promise<void> {
    return apiFetch<void>(`/wishlist/${productId}`, {
      method: 'DELETE',
    })
  },
}
