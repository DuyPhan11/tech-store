import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router'
import { Button } from '../../../components/ui/Button'
import { ApiError } from '../../../lib/api/apiClient'
import { cartApi } from '../../../lib/api/cartApi'
import { catalogApi } from '../../../lib/api/catalogApi'
import { ProductCard } from '../ProductCard'
import { ProductGallery } from './ProductGallery'
import { ProductReviewsSection } from '../../reviews/ProductReviewsSection'
import { useWishlist } from '../../wishlist/WishlistContext'
import { apiProductDetailSource } from './apiProductDetailSource'
import { categories as defaultCategories, brands as defaultBrands, catalogProducts } from '../catalogData'
import type { CatalogOption, CatalogProduct, ProductDetail, ProductDetailSource } from '../list/catalogTypes'
import styles from './ProductDetailPage.module.css'

const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })

export interface ProductDetailPageProps {
  source?: ProductDetailSource
  categories?: readonly CatalogOption[]
  brands?: readonly CatalogOption[]
  onAddToCart?: (productId: string, quantity: number) => void
  onBuyNow?: (payload: { source: 'BUY_NOW'; productId: string; quantity: number }) => void
}

type DetailState =
  | { status: 'loading' }
  | { status: 'error'; isNotFound?: boolean; message?: string }
  | { status: 'ready'; data: ProductDetail }

export function ProductDetailPage({
  source = apiProductDetailSource,
  categories = defaultCategories,
  brands = defaultBrands,
  onAddToCart,
  onBuyNow,
}: ProductDetailPageProps) {
  const { slug } = useParams<{ slug: string }>()
  const navigate = useNavigate()
  const [state, setState] = useState<DetailState>({ status: 'loading' })
  const [quantity, setQuantity] = useState(1)
  const [attempt, setAttempt] = useState(0)
  const [addingToCart, setAddingToCart] = useState(false)
  const [cartFeedback, setCartFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null)
  const [liveRelatedProducts, setLiveRelatedProducts] = useState<CatalogProduct[] | null>(null)
  const { isWishlisted, toggleWishlist } = useWishlist()

  useEffect(() => {
    const controller = new AbortController()

    if (!slug) {
      Promise.resolve().then(() => {
        if (!controller.signal.aborted) setState({ status: 'error', isNotFound: true })
      })
      return () => controller.abort()
    }

    source(slug, controller.signal)
      .then(data => {
        if (!controller.signal.aborted) {
          setState({ status: 'ready', data })
          setQuantity(1)
        }
      })
      .catch((err: unknown) => {
        if (!controller.signal.aborted) {
          const isNotFound = (err instanceof ApiError && err.status === 404)
            || (err instanceof Error && err.name === 'ProductNotFoundError')
          setState({
            status: 'error',
            isNotFound,
            message: err instanceof Error ? err.message : undefined,
          })
        }
      })

    return () => controller.abort()
  }, [slug, source, attempt])

  const loadedProductId = state.status === 'ready' ? state.data.id : null
  const loadedCategoryId = state.status === 'ready' ? state.data.categoryId : null

  useEffect(() => {
    if (!loadedProductId || !loadedCategoryId) return
    const controller = new AbortController()
    catalogApi
      .getProducts(
        { keyword: '', category: loadedCategoryId, brand: '', sort: 'default', page: 1, size: 8 },
        controller.signal
      )
      .then(async page => {
        if (controller.signal.aborted) return
        let filtered = page.products.filter(p => p.id !== loadedProductId)
        if (filtered.length < 4) {
          try {
            const fallbackPage = await catalogApi.getProducts(
              { keyword: '', category: '', brand: '', sort: 'default', page: 1, size: 12 },
              controller.signal
            )
            if (controller.signal.aborted) return
            const seen = new Set([loadedProductId, ...filtered.map(p => p.id)])
            for (const p of fallbackPage.products) {
              if (!seen.has(p.id)) {
                filtered = [...filtered, p]
                seen.add(p.id)
                if (filtered.length >= 4) break
              }
            }
          } catch {
            // Keep whatever items were found in the primary category
          }
        }
        setLiveRelatedProducts(filtered.slice(0, 4))
      })
      .catch(() => {
        if (!controller.signal.aborted) setLiveRelatedProducts(null)
      })
    return () => controller.abort()
  }, [loadedProductId, loadedCategoryId])

  if (state.status === 'loading') {
    return <p role="status" className={styles.message}>Đang tải thông tin sản phẩm…</p>
  }

  if (state.status === 'error') {
    if (state.isNotFound !== false) {
      return (
        <div className={styles.message} role="alert">
          <h2>Không tìm thấy sản phẩm</h2>
          <p>Sản phẩm không tồn tại hoặc đã ngừng kinh doanh.</p>
          <Button variant="primary" onClick={() => navigate('/products')}>
            Quay lại danh sách sản phẩm
          </Button>
        </div>
      )
    }

    return (
      <div className={styles.message} role="alert">
        <h2>Không thể tải thông tin sản phẩm</h2>
        <p>{state.message || 'Đã có lỗi xảy ra khi kết nối máy chủ. Vui lòng thử lại.'}</p>
        <div style={{ display: 'flex', gap: 'var(--ts-space-12)', justifyContent: 'center', marginTop: 'var(--ts-space-16)' }}>
          <Button variant="primary" onClick={() => setAttempt(a => a + 1)}>
            Thử lại
          </Button>
          <Button variant="outline" onClick={() => navigate('/products')}>
            Quay lại danh sách sản phẩm
          </Button>
        </div>
      </div>
    )
  }

  const product = state.data
  const brand = brands.find(b => b.id === product.brandId)
  const brandName = brand?.name || product.brandName
  const category = categories.find(c => c.id === product.categoryId)
  const categoryName = category?.name || product.categoryName

  // Sản phẩm liên quan cùng danh mục từ DB (tối đa 4 sản phẩm, không gồm sản phẩm hiện tại)
  const relatedProducts = (liveRelatedProducts ?? catalogProducts
    .filter(p => p.categoryId === product.categoryId && p.id !== product.id)
    .slice(0, 4))

  const handleDecrease = () => {
    setQuantity(prev => Math.max(1, prev - 1))
  }

  const handleIncrease = () => {
    setQuantity(prev => Math.min(product.maxBranchQuantity, prev + 1))
  }

  const handleQuantityChange = (val: string) => {
    const num = parseInt(val, 10)
    if (isNaN(num) || num < 1) {
      setQuantity(1)
    } else {
      setQuantity(Math.min(product.maxBranchQuantity, num))
    }
  }

  const handleAddToCartClick = async () => {
    if (onAddToCart) {
      onAddToCart(product.id, quantity)
      return
    }
    const numId = Number(product.id)
    if (!isNaN(numId) && numId > 0) {
      try {
        setAddingToCart(true)
        setCartFeedback(null)
        const updatedCart = await cartApi.addItem(numId, quantity)
        if (typeof window !== 'undefined') {
          window.dispatchEvent(new CustomEvent('techstore:cart-updated', { detail: updatedCart }))
        }
        setCartFeedback({
          type: 'success',
          text: `Đã thêm ${quantity} sản phẩm vào giỏ hàng.`,
        })
      } catch (err: unknown) {
        if (err && typeof err === 'object' && 'status' in err && (err as { status: number }).status === 401) {
          navigate('/login?redirect=' + encodeURIComponent(window.location.pathname))
        } else {
          setCartFeedback({
            type: 'error',
            text: (err as Error)?.message || 'Không thể thêm sản phẩm vào giỏ hàng',
          })
        }
      } finally {
        setAddingToCart(false)
      }
    }
  }

  const handleBuyNowClick = () => {
    if (onBuyNow) {
      onBuyNow({ source: 'BUY_NOW', productId: product.id, quantity })
      return
    }
    const slugQuery = product.slug ? `&slug=${encodeURIComponent(product.slug)}` : ''
    navigate(`/checkout?source=BUY_NOW&productId=${product.id}&quantity=${quantity}${slugQuery}`, {
      state: { product, quantity },
    })
  }

  return (
    <div className={styles.detailContainer}>
      {/* 1. Breadcrumb điều hướng */}
      <nav aria-label="Đường dẫn trang" className={styles.breadcrumb}>
        <a href="/">Trang chủ</a>
        <span className={styles.breadcrumbSeparator} aria-hidden="true">/</span>
        <a href="/products">Sản phẩm</a>
        {categoryName && (
          <>
            <span className={styles.breadcrumbSeparator} aria-hidden="true">/</span>
            <a href={`/products?category=${product.categoryId}`}>{categoryName}</a>
          </>
        )}
        <span className={styles.breadcrumbSeparator} aria-hidden="true">/</span>
        <span aria-current="page" className={styles.breadcrumbCurrent}>{product.name}</span>
      </nav>

      {/* 2. Khối chính: Thư viện ảnh + Thông tin & Mua sắm */}
      <div className={styles.productMain}>
        <ProductGallery images={product.images} productName={product.name} />

        <div className={styles.productInfo}>
          <div className={styles.headerMeta}>
            {brandName && <span className={styles.brand}>{brandName}</span>}
            <span className={styles.sku}>SKU: {product.sku}</span>
          </div>

          <h1 className={styles.productTitle}>{product.name}</h1>

          <div className={styles.priceWrapper}>
            <span className={styles.price}>{currency.format(product.priceVnd)}</span>
          </div>

          {/* Trạng thái tồn kho theo chi nhánh ACTIVE */}
          <div className={styles.stockStatus}>
            <span
              className={`${styles.stockBadge} ${product.inStock ? styles.stockIn : styles.stockOut}`}
              role="status"
            >
              {product.inStock ? 'Còn hàng' : 'Hết hàng'}
            </span>
            {product.inStock && product.maxBranchQuantity > 0 && (
              <span className={styles.stockNote}>
                (Khả dụng tối đa {product.maxBranchQuantity} tại một chi nhánh)
              </span>
            )}
          </div>

          {/* Chọn số lượng & Thao tác giỏ hàng / Mua ngay */}
          <div className={styles.purchaseSection}>
            <div className={styles.quantityGroup}>
              <span className={styles.quantityLabel}>Số lượng:</span>
              <div className={styles.quantityControls}>
                <button
                  type="button"
                  aria-label="Giảm số lượng"
                  className={styles.quantityBtn}
                  onClick={handleDecrease}
                  disabled={!product.inStock || quantity <= 1}
                >
                  −
                </button>
                <input
                  type="number"
                  aria-label="Số lượng sản phẩm"
                  className={styles.quantityInput}
                  value={product.inStock ? quantity : 0}
                  min={product.inStock ? 1 : 0}
                  max={product.inStock ? product.maxBranchQuantity : 0}
                  disabled={!product.inStock}
                  onChange={e => handleQuantityChange(e.target.value)}
                />
                <button
                  type="button"
                  aria-label="Tăng số lượng"
                  className={styles.quantityBtn}
                  onClick={handleIncrease}
                  disabled={!product.inStock || quantity >= product.maxBranchQuantity}
                >
                  +
                </button>
              </div>
            </div>

            <div className={styles.actionButtons}>
              <Button
                variant="outline"
                disabled={!product.inStock || addingToCart}
                onClick={handleAddToCartClick}
              >
                {addingToCart ? 'Đang thêm...' : 'Thêm vào giỏ hàng'}
              </Button>
              <Button
                variant="primary"
                disabled={!product.inStock}
                onClick={handleBuyNowClick}
              >
                Mua ngay
              </Button>
              <button
                type="button"
                className={`${styles.wishlistIconBtn} ${isWishlisted(product.id) ? styles.wishlistIconBtnActive : ''}`}
                aria-label={isWishlisted(product.id) ? 'Bỏ khỏi yêu thích' : 'Thêm vào yêu thích'}
                title={isWishlisted(product.id) ? 'Bỏ khỏi yêu thích' : 'Thêm vào yêu thích'}
                aria-pressed={isWishlisted(product.id)}
                onClick={() => {
                  void toggleWishlist(product.id)
                }}
              >
                <svg
                  width="18"
                  height="18"
                  viewBox="0 0 24 24"
                  fill={isWishlisted(product.id) ? 'currentColor' : 'none'}
                  stroke="currentColor"
                  strokeWidth="2"
                >
                  <path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z" />
                </svg>
              </button>
            </div>

            {cartFeedback && (
              <div
                role="status"
                style={{
                  marginTop: '10px',
                  padding: '10px 14px',
                  borderRadius: '8px',
                  fontSize: '13px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '12px',
                  background: cartFeedback.type === 'success' ? '#ecfdf5' : '#fef2f2',
                  color: cartFeedback.type === 'success' ? '#065f46' : '#991b1b',
                  border: `1px solid ${cartFeedback.type === 'success' ? '#a7f3d0' : '#fecaca'}`,
                }}
              >
                <span>{cartFeedback.text}</span>
                {cartFeedback.type === 'success' && (
                  <button
                    type="button"
                    onClick={() => navigate('/cart')}
                    style={{
                      background: 'transparent',
                      border: 'none',
                      color: '#0156ff',
                      fontWeight: 600,
                      cursor: 'pointer',
                      whiteSpace: 'nowrap',
                      padding: 0,
                    }}
                  >
                    Xem giỏ hàng →
                  </button>
                )}
              </div>
            )}
          </div>

          {relatedProducts.length > 0 && (
            <div
              style={{
                marginTop: '20px',
                paddingTop: '16px',
                borderTop: '1px solid #e2e8f0',
              }}
            >
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  marginBottom: '12px',
                }}
              >
                <h3 style={{ margin: 0, fontSize: '14px', fontWeight: 700, color: '#0f172a' }}>
                  Sản phẩm tương tự
                </h3>
                {product.categoryId && (
                  <a
                    href={`/products?category=${product.categoryId}`}
                    style={{ fontSize: '12px', color: '#0156ff', textDecoration: 'none', fontWeight: 600 }}
                  >
                    Xem tất cả →
                  </a>
                )}
              </div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', columnGap: '20px', rowGap: '4px' }}>
                {relatedProducts.slice(0, 4).map(rel => (
                  <a
                    key={rel.id}
                    href={`/products/${rel.slug}`}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '10px',
                      padding: '10px 2px',
                      borderBottom: '1px solid #cacdd8',
                      textDecoration: 'none',
                      color: 'inherit',
                      minWidth: 0,
                    }}
                  >
                    <img
                      src={rel.image}
                      alt={rel.name}
                      style={{
                        width: '48px',
                        height: '48px',
                        objectFit: 'contain',
                        flexShrink: 0,
                        borderRadius: '4px',
                      }}
                    />
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div
                        style={{
                          fontSize: '12px',
                          fontWeight: 600,
                          color: '#0f172a',
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                          display: '-webkit-box',
                          WebkitLineClamp: 2,
                          WebkitBoxOrient: 'vertical',
                          lineHeight: 1.3,
                        }}
                      >
                        {rel.name}
                      </div>
                      <div style={{ fontSize: '13px', fontWeight: 700, color: '#0156ff', marginTop: '4px' }}>
                        {currency.format(rel.priceVnd)}
                      </div>
                    </div>
                  </a>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      {/* 3. Mô tả chi tiết */}
      <section aria-labelledby="desc-heading" className={styles.sectionGroup}>
        <h2 id="desc-heading" className={styles.sectionTitle}>Mô tả sản phẩm</h2>
        <p className={styles.descriptionText}>
          {product.description || 'Đang cập nhật mô tả cho sản phẩm này.'}
        </p>
      </section>

      {/* 4. Bảng thông số kỹ thuật */}
      {product.specifications.length > 0 && (
        <section aria-labelledby="specs-heading" className={styles.sectionGroup}>
          <h2 id="specs-heading" className={styles.sectionTitle}>Thông số kỹ thuật</h2>
          <table className={styles.specTable}>
            <tbody>
              {product.specifications.map((spec, index) => (
                <tr key={index} className={styles.specRow}>
                  <th scope="row" className={styles.specLabel}>{spec.label}</th>
                  <td className={styles.specValue}>{spec.value}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      {/* 5. Khu vực Đánh giá sản phẩm (UC09) */}
      <section aria-labelledby="reviews-heading" className={styles.sectionGroup}>
        <h2 id="reviews-heading" className={styles.sectionTitle}>Đánh giá từ khách hàng</h2>
        <ProductReviewsSection productId={Number(product.id)} />
      </section>

      {/* 6. Sản phẩm liên quan (Tái sử dụng ProductCard) */}
      {relatedProducts.length > 0 && (
        <section aria-labelledby="related-heading" className={styles.relatedSection}>
          <h2 id="related-heading" className={styles.relatedTitle}>Sản phẩm liên quan</h2>
          <div className={styles.relatedGrid}>
            {relatedProducts.map(rel => (
              <ProductCard
                key={rel.id}
                product={rel}
                brandName={brands.find(b => b.id === rel.brandId)?.name}
              />
            ))}
          </div>
        </section>
      )}
    </div>
  )
}
