import type { CartItemDto } from './cartTypes'

/**
 * Phan tich danh sach cartItemId tu query param ?items=1,2,3 hoac chuoi bat ky.
 * Loai bo gia tri khong hop le va loai bo trung lap nhung giu thu tu.
 */
export function parseSelectedCartItemIds(raw: string | null | undefined): number[] {
  if (!raw) return []
  const seen = new Set<number>()
  const result: number[] = []
  for (const part of raw.split(',')) {
    const trimmed = part.trim()
    if (!/^\d+$/.test(trimmed)) continue
    const id = Number(trimmed)
    if (Number.isSafeInteger(id) && id > 0 && !seen.has(id)) {
      seen.add(id)
      result.push(id)
    }
  }
  return result
}

/**
 * Dong bo danh sach ID dang chon khi gio hang thay doi.
 * Lan dau load se chon mac dinh tat ca san pham; cac lan sau chi giu nhung ID con ton tai.
 */
export function reconcileSelectedIds(
  prevSelected: readonly number[],
  items: readonly CartItemDto[],
  initialized: boolean,
): number[] {
  if (!initialized) {
    return items.map(item => item.id)
  }
  const available = new Set(items.map(item => item.id))
  return prevSelected.filter(id => available.has(id))
}

/**
 * Loc cac mon hang cho luong Checkout:
 * - requestedIds === null: khong chi dinh rieng -> lay toan bo gio (vi du tu mini-cart).
 * - requestedIds !== null: chi lay dung cac dong nam trong danh sach da chon.
 */
export function filterCheckoutCartItems<T extends { id: number }>(
  items: readonly T[],
  requestedIds: readonly number[] | null,
): T[] {
  if (requestedIds === null) return [...items]
  const wanted = new Set(requestedIds)
  return items.filter(item => wanted.has(item.id))
}

export function selectedCartSubtotal(
  items: readonly CartItemDto[],
  selectedIds: readonly number[],
): number {
  if (selectedIds.length === 0) return 0
  const selectedSet = new Set(selectedIds)
  return items.reduce((sum, item) => {
    if (!selectedSet.has(item.id)) return sum
    const lineTotal = typeof item.subtotalVnd === 'number' ? item.subtotalVnd : item.priceVnd * item.quantity
    return sum + lineTotal
  }, 0)
}
