import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useAuth } from '../auth/AuthContext'
import { wishlistApi } from '../../lib/api/wishlistApi'
import type { WishlistItemResponse } from './wishlistTypes'

interface WishlistContextValue {
  items: WishlistItemResponse[]
  wishlistIds: Set<number>
  isLoading: boolean
  isWishlisted: (productId: number | string) => boolean
  toggleWishlist: (productId: number | string) => Promise<boolean>
  removeFromWishlist: (productId: number) => Promise<void>
  refreshWishlist: () => Promise<void>
}

const DEFAULT_VALUE: WishlistContextValue = {
  items: [],
  wishlistIds: new Set<number>(),
  isLoading: false,
  isWishlisted: () => false,
  toggleWishlist: async () => false,
  removeFromWishlist: async () => {},
  refreshWishlist: async () => {},
}

const WishlistContext = createContext<WishlistContextValue | null>(null)

export function WishlistProvider({ children }: { children: ReactNode }) {
  const { user, isAuthenticated } = useAuth()
  const isCustomer = Boolean(isAuthenticated && user?.roles?.includes('ROLE_CUSTOMER'))

  const [items, setItems] = useState<WishlistItemResponse[]>([])
  const [isLoading, setIsLoading] = useState(false)

  const refreshWishlist = useCallback(async () => {
    if (!isCustomer) {
      setItems([])
      return
    }
    setIsLoading(true)
    try {
      const data = await wishlistApi.getWishlist()
      setItems(data)
    } catch {
      // Keep previous list on transient errors
    } finally {
      setIsLoading(false)
    }
  }, [isCustomer])

  useEffect(() => {
    void refreshWishlist()
  }, [refreshWishlist])

  const wishlistIds = useMemo(() => new Set(items.map(i => i.productId)), [items])

  const isWishlisted = useCallback(
    (productId: number | string) => {
      const numId = Number(productId)
      return !Number.isNaN(numId) && numId > 0 && wishlistIds.has(numId)
    },
    [wishlistIds]
  )

  const toggleWishlist = useCallback(
    async (productId: number | string): Promise<boolean> => {
      const numId = Number(productId)
      if (Number.isNaN(numId) || numId <= 0) return false

      if (!isAuthenticated) {
        if (typeof window !== 'undefined') {
          window.location.assign('/login?redirect=' + encodeURIComponent(window.location.pathname + window.location.search))
        }
        return false
      }

      if (wishlistIds.has(numId)) {
        await wishlistApi.removeFromWishlist(numId)
        setItems(prev => prev.filter(i => i.productId !== numId))
        return false
      }

      const added = await wishlistApi.addToWishlist(numId)
      setItems(prev => [added, ...prev.filter(i => i.productId !== numId)])
      return true
    },
    [isAuthenticated, wishlistIds]
  )

  const removeFromWishlist = useCallback(async (productId: number) => {
    await wishlistApi.removeFromWishlist(productId)
    setItems(prev => prev.filter(i => i.productId !== productId))
  }, [])

  const value = useMemo<WishlistContextValue>(
    () => ({
      items,
      wishlistIds,
      isLoading,
      isWishlisted,
      toggleWishlist,
      removeFromWishlist,
      refreshWishlist,
    }),
    [items, wishlistIds, isLoading, isWishlisted, toggleWishlist, removeFromWishlist, refreshWishlist]
  )

  return <WishlistContext.Provider value={value}>{children}</WishlistContext.Provider>
}

export function useWishlist(): WishlistContextValue {
  return useContext(WishlistContext) ?? DEFAULT_VALUE
}
