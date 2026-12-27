import type { CatalogPage, CatalogProduct, CatalogQuery, ProductDetail } from '../catalog/list/catalogTypes'

export interface BuyNowStateProduct {
  id: number | string
  name: string
  image?: string
  priceVnd: number
  sku?: string
}

export interface BuyNowItem {
  id: string
  productId: number
  name: string
  image: string
  priceVnd: number
  quantity: number
  sku: string
}

const CATALOG_LOOKUP_PAGE_SIZE = 48
const MAX_CATALOG_LOOKUP_PAGES = 20

/**
 * Quet danh sach san pham theo tung trang (toi da 48 sp/trang) khi URL Buy Now
 * chi co productId ma khong co state hoac slug (vi du sau khi redirect dang nhap).
 */
export async function findProductByIdAcrossCatalog(
  productId: string,
  fetchCatalogPage: (query: CatalogQuery) => Promise<CatalogPage>,
): Promise<CatalogProduct | null> {
  let currentPage = 1
  let fetchedCount = 0

  while (currentPage <= MAX_CATALOG_LOOKUP_PAGES) {
    const catalogPage = await fetchCatalogPage({
      keyword: '',
      category: '',
      brand: '',
      sort: 'default',
      page: currentPage,
      size: CATALOG_LOOKUP_PAGE_SIZE,
    })

    const found = catalogPage.products.find(p => String(p.id) === String(productId))
    if (found) return found

    fetchedCount += catalogPage.products.length
    if (catalogPage.products.length === 0 || fetchedCount >= catalogPage.total) {
      return null
    }
    currentPage += 1
  }

  return null
}

export async function resolveBuyNowItem(options: {
  stateProduct?: BuyNowStateProduct | null
  slugParam?: string | null
  productIdParam?: string | null
  quantity: number
  fetchBySlug: (slug: string) => Promise<ProductDetail>
  fetchCatalogPage: (query: CatalogQuery) => Promise<CatalogPage>
}): Promise<BuyNowItem | null> {
  const { stateProduct, slugParam, productIdParam, quantity, fetchBySlug, fetchCatalogPage } = options

  if (stateProduct) {
    return {
      id: String(stateProduct.id),
      productId: Number(stateProduct.id),
      name: stateProduct.name,
      image: stateProduct.image || '',
      priceVnd: stateProduct.priceVnd,
      quantity,
      sku: stateProduct.sku || '',
    }
  }

  if (slugParam) {
    try {
      const detail = await fetchBySlug(slugParam)
      return {
        id: String(detail.id),
        productId: Number(detail.id),
        name: detail.name,
        image: detail.image || '',
        priceVnd: detail.priceVnd,
        quantity,
        sku: detail.sku || detail.slug || '',
      }
    } catch (err) {
      if (!productIdParam) throw err
    }
  }

  if (productIdParam) {
    const found = await findProductByIdAcrossCatalog(productIdParam, fetchCatalogPage)
    if (!found) return null
    return {
      id: String(found.id),
      productId: Number(found.id),
      name: found.name,
      image: found.image || '',
      priceVnd: found.priceVnd,
      quantity,
      sku: found.slug || '',
    }
  }

  return null
}
