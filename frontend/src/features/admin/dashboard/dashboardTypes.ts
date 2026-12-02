/** UC17 — kiểu dữ liệu & hàm hiển thị dashboard doanh thu (ADR-030). */

export type DashboardDays = 7 | 30 | 90

export interface DashboardSummary {
  revenue: number
  previousRevenue: number
  revenueChangePercent: number | null
  completedOrders: number
  newOrders: number
  pendingOrders: number
  cancelledOrders: number
  newCustomers: number
  averageOrderValue: number | null
  lowStockCount: number
}

export interface DayRevenue { date: string; revenue: number; orders: number }
export interface BranchRevenue { branchId: number; branchName: string; revenue: number; orders: number; percent: number }
export interface TopProduct { productId: number; productName: string; sku: string; quantity: number; revenue: number }
export interface LowStockItem { productId: number; productName: string; sku: string; branchName: string; quantity: number; minStockAlert: number }

export interface DashboardData {
  days: DashboardDays
  branchId: number | null
  from: string
  to: string
  summary: DashboardSummary
  revenueByDay: DayRevenue[]
  revenueByBranch: BranchRevenue[]
  topProducts: TopProduct[]
  lowStock: LowStockItem[]
}

export const DAY_OPTIONS: DashboardDays[] = [7, 30, 90]

const vndFormat = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 })

export function formatVnd(amount: number | null | undefined): string {
  return vndFormat.format(Math.round(Number(amount ?? 0)))
}

/** Rút gọn cho nhãn biểu đồ: 1.250.000 → "1,3 tr"; 0 → "0". */
export function formatShortVnd(amount: number): string {
  const v = Number(amount) || 0
  if (v === 0) return '0'
  if (v >= 1_000_000_000) return `${(v / 1_000_000_000).toLocaleString('vi-VN', { maximumFractionDigits: 1 })} tỷ`
  if (v >= 1_000_000) return `${(v / 1_000_000).toLocaleString('vi-VN', { maximumFractionDigits: 1 })} tr`
  return `${Math.round(v / 1000).toLocaleString('vi-VN')}k`
}

/** "+12,5%" / "-3%" / "0%"; null (kỳ trước = 0) → null để UI hiện "Chưa có kỳ trước". */
export function formatChange(percent: number | null | undefined): string | null {
  if (percent == null) return null
  const v = Number(percent)
  const text = `${Math.abs(v).toLocaleString('vi-VN', { maximumFractionDigits: 1 })}%`
  return v > 0 ? `+${text}` : v < 0 ? `-${text}` : '0%'
}

/** Chiều cao cột (%) so với ngày cao nhất; ngày 0 → 0%, ngày có doanh thu tối thiểu 2% để còn nhìn thấy. */
export function barHeights(values: number[]): number[] {
  const max = Math.max(0, ...values.map(Number))
  if (max <= 0) return values.map(() => 0)
  return values.map(v => (Number(v) <= 0 ? 0 : Math.max(2, Math.round((Number(v) / max) * 100))))
}

/** "2026-11-26" → "26/11"; kèm thứ khi khoảng 7 ngày. */
export function dayLabel(isoDate: string, withWeekday: boolean): string {
  const [y, m, d] = isoDate.split('-').map(Number)
  const base = `${String(d).padStart(2, '0')}/${String(m).padStart(2, '0')}`
  if (!withWeekday) return base
  const wd = new Date(y, m - 1, d).getDay()
  return `${wd === 0 ? 'CN' : `T${wd + 1}`} ${base}`
}

/** Hiện nhãn thưa cho 30/90 ngày để không chồng chữ: 7 → mọi ngày, 30 → mỗi 5 ngày, 90 → mỗi 15 ngày (luôn có ngày cuối). */
export function showDayLabel(index: number, total: number): boolean {
  if (total <= 7) return true
  const step = total <= 30 ? 5 : 15
  return index % step === 0 || index === total - 1
}
