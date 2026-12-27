import { useMemo, useState } from 'react'
import { expandCategoryFilterIds, type PublicBrand, type PublicCategory } from '../../catalog/list/catalogTypes'
import type { AdminProduct } from '../products/adminProductTypes'
import styles from '../Admin.module.css'

interface InventoryProductPickerProps {
  label: string
  products: AdminProduct[] | null
  categories: PublicCategory[]
  brands: PublicBrand[]
  selectedProductId: string
  onSelectProduct: (productId: string) => void
  branchIdForStock: string
  branchNameForStock?: string
  stockMap: ReadonlyMap<string, number>
  isTransfer?: boolean
  error?: string
}

export function InventoryProductPicker({
  label,
  products,
  categories,
  brands,
  selectedProductId,
  onSelectProduct,
  branchIdForStock,
  branchNameForStock,
  stockMap,
  isTransfer = false,
  error,
}: InventoryProductPickerProps) {
  const [search, setSearch] = useState('')
  const [categoryFilter, setCategoryFilter] = useState('ALL')
  const [brandFilter, setBrandFilter] = useState('ALL')
  const [onlyInStock, setOnlyInStock] = useState(false)
  const [pickerOpen, setPickerOpen] = useState(true)

  const selectedProduct = useMemo(
    () => (products ?? []).find(p => String(p.id) === selectedProductId) ?? null,
    [products, selectedProductId],
  )

  const matchedCategoryIds = useMemo(
    () => expandCategoryFilterIds(categoryFilter, categories),
    [categoryFilter, categories],
  )

  const getStockAtBranch = (productId: number): number | null => {
    if (!branchIdForStock) return null
    return stockMap.get(`${productId}:${branchIdForStock}`) ?? 0
  }

  const filteredProducts = useMemo(() => {
    const keyword = search.trim().toLowerCase()
    return (products ?? []).filter(p => {
      if (keyword && !p.name.toLowerCase().includes(keyword) && !p.sku.toLowerCase().includes(keyword)) {
        return false
      }
      if (matchedCategoryIds !== null && !matchedCategoryIds.has(p.categoryId)) {
        return false
      }
      if (brandFilter !== 'ALL' && String(p.brandId) !== brandFilter) {
        return false
      }
      if (onlyInStock && branchIdForStock) {
        const branchQty = stockMap.get(`${p.id}:${branchIdForStock}`) ?? 0
        if (branchQty <= 0) return false
      }
      return true
    })
  }, [products, search, matchedCategoryIds, brandFilter, onlyInStock, branchIdForStock, stockMap])

  const renderStockBadge = (product: AdminProduct) => {
    const branchQty = getStockAtBranch(product.id)
    if (branchQty === null) {
      return (
        <span className={`${styles.badge} ${product.totalStock > 0 ? styles.badgeInStock : styles.badgeOutOfStock}`}>
          Tổng tồn: {product.totalStock}
        </span>
      )
    }
    const cls = branchQty <= 0
      ? styles.badgeOutOfStock
      : branchQty <= 5
        ? styles.badgeLowStock
        : styles.badgeInStock
    return (
      <span className={`${styles.badge} ${cls}`}>
        {branchNameForStock ? `Tồn kho (${branchNameForStock}): ${branchQty}` : `Tồn: ${branchQty}`}
      </span>
    )
  }

  return (
    <div className={styles.formGroup}>
      <div className={styles.pickerHeaderRow}>
        <label htmlFor="picker-search-input">{label}</label>
        {selectedProduct && !pickerOpen && (
          <button
            type="button"
            className={styles.actionBtn}
            onClick={() => setPickerOpen(true)}
          >
            Đổi sản phẩm
          </button>
        )}
      </div>

      {selectedProduct && (
        <div className={styles.pickerSelectedCard}>
          <div className={styles.productCell} style={{ flex: 1, minWidth: 0 }}>
            {selectedProduct.primaryImageUrl ? (
              <img src={selectedProduct.primaryImageUrl} alt={selectedProduct.name} className={styles.productThumb} />
            ) : (
              <div className={styles.productThumb} aria-hidden="true" style={{ background: '#F5F7FF' }} />
            )}
            <div className={styles.productMeta} style={{ minWidth: 0 }}>
              <span className={styles.productName}>{selectedProduct.name}</span>
              <span className={styles.subText}>
                SKU: <code>{selectedProduct.sku}</code> · {selectedProduct.categoryName} · {selectedProduct.brandName}
              </span>
            </div>
          </div>
          <div className={styles.pickerSelectedMeta}>
            {renderStockBadge(selectedProduct)}
          </div>
        </div>
      )}

      {isTransfer && selectedProduct && getStockAtBranch(selectedProduct.id) === 0 && (
        <span className={styles.fieldError}>
          Chi nhánh xuất ({branchNameForStock || 'đã chọn'}) hiện chưa có tồn sản phẩm này (0 chiếc).
        </span>
      )}

      {(pickerOpen || !selectedProduct) && (
        <div
          className={`${styles.pickerPanel} ${error ? styles.pickerPanelInvalid : ''}`}
          role="region"
          aria-label="Bảng chọn sản phẩm"
        >
          <div className={styles.pickerFilters}>
            <input
              id="picker-search-input"
              type="text"
              placeholder="Tìm tên sản phẩm hoặc mã SKU..."
              value={search}
              onChange={e => setSearch(e.target.value)}
              className={styles.pickerSearchInput}
            />
            <select
              value={categoryFilter}
              onChange={e => setCategoryFilter(e.target.value)}
              aria-label="Lọc sản phẩm theo danh mục"
              className={styles.pickerSelect}
            >
              <option value="ALL">Tất cả danh mục</option>
              {categories.map(c => (
                <option key={c.id} value={String(c.id)}>{c.name}</option>
              ))}
            </select>
            <select
              value={brandFilter}
              onChange={e => setBrandFilter(e.target.value)}
              aria-label="Lọc sản phẩm theo hãng"
              className={styles.pickerSelect}
            >
              <option value="ALL">Tất cả hãng</option>
              {brands.map(b => (
                <option key={b.id} value={String(b.id)}>{b.name}</option>
              ))}
            </select>
          </div>

          {branchIdForStock && (
            <div className={styles.pickerSubFilterRow}>
              <label className={styles.pickerCheckboxLabel}>
                <input
                  type="checkbox"
                  checked={onlyInStock}
                  onChange={e => setOnlyInStock(e.target.checked)}
                />
                <span>Chỉ hiện sản phẩm còn hàng tại {branchNameForStock || 'chi nhánh đang chọn'}</span>
              </label>
              <span className={styles.subText} style={{ marginTop: 0 }}>
                {products === null ? 'Đang tải...' : `${filteredProducts.length} sản phẩm phù hợp`}
              </span>
            </div>
          )}

          <div className={styles.pickerList} role="listbox" aria-label="Danh sách sản phẩm">
            {products === null ? (
              <div className={styles.pickerEmpty}>Đang tải danh sách sản phẩm...</div>
            ) : filteredProducts.length === 0 ? (
              <div className={styles.pickerEmpty}>Không tìm thấy sản phẩm nào khớp bộ lọc.</div>
            ) : (
              filteredProducts.map(product => {
                const isSelected = String(product.id) === selectedProductId
                const branchQty = getStockAtBranch(product.id)
                const stockClass = branchQty === null
                  ? (product.totalStock > 0 ? styles.badgeInStock : styles.badgeOutOfStock)
                  : branchQty <= 0
                    ? styles.badgeOutOfStock
                    : branchQty <= 5
                      ? styles.badgeLowStock
                      : styles.badgeInStock
                return (
                  <button
                    key={product.id}
                    type="button"
                    role="option"
                    aria-selected={isSelected}
                    className={`${styles.pickerRow} ${isSelected ? styles.pickerRowSelected : ''}`}
                    onClick={() => {
                      onSelectProduct(String(product.id))
                      setPickerOpen(false)
                    }}
                  >
                    {product.primaryImageUrl ? (
                      <img src={product.primaryImageUrl} alt="" className={styles.pickerThumb} />
                    ) : (
                      <div className={styles.pickerThumb} aria-hidden="true" style={{ background: '#F5F7FF' }} />
                    )}
                    <div className={styles.pickerRowInfo}>
                      <span className={styles.pickerRowName}>{product.name}</span>
                      <span className={styles.pickerRowMeta}>
                        SKU: <code>{product.sku}</code> · {product.categoryName} · {product.brandName}
                      </span>
                    </div>
                    <span className={`${styles.badge} ${stockClass}`}>
                      {branchQty === null ? `Tổng: ${product.totalStock}` : `Tồn: ${branchQty}`}
                    </span>
                  </button>
                )
              })
            )}
          </div>
        </div>
      )}

      {error && <span className={styles.fieldError}>{error}</span>}
    </div>
  )
}
