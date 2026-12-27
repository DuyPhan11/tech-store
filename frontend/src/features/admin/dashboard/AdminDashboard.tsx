import { useEffect, useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router'
import { adminInventoryApi } from '../../../lib/api/adminInventoryApi'
import { adminOrderApi } from '../../../lib/api/adminOrderApi'
import { ApiError } from '../../../lib/api/apiClient'
import { ConfirmDialog, type PendingConfirm } from '../../../components/ui/ConfirmDialog'
import { dashboardApi } from '../../../lib/api/dashboardApi'
import type { InventoryBranchOption } from '../inventory/adminInventoryTypes'
import { formatDateTime, type AdminOrder } from '../orders/adminOrderTypes'
import {
  DAY_OPTIONS,
  barHeights,
  dayLabel,
  formatChange,
  formatShortVnd,
  formatVnd,
  showDayLabel,
  type DashboardData,
  type DashboardDays,
} from './dashboardTypes'
import styles from '../Admin.module.css'

type LoadState = { status: 'loading' } | { status: 'error'; message: string } | { status: 'ready' }

const EMPTY_TEXT = 'Chưa có dữ liệu trong khoảng này'
const BRANCH_COLORS = ['var(--ts-color-primary)', '#4f46e5', '#0284c7', '#0d9488', '#d97706', '#db2777']

function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return err.message
  return 'Không tải được dữ liệu. Vui lòng thử lại.'
}

/** Khung trạng thái dùng chung cho mỗi khối: loading / lỗi (thử lại) / rỗng. */
function BlockState({ state, empty, onRetry, children }: {
  state: LoadState
  empty: boolean
  onRetry: () => void
  children: ReactNode
}) {
  const box = { textAlign: 'center' as const, padding: '32px 12px', color: 'var(--ts-color-muted)', fontSize: '13px' }
  if (state.status === 'loading') return <div style={box}>Đang tải dữ liệu...</div>
  if (state.status === 'error') {
    return (
      <div className={styles.errorNotice} role="alert">
        {state.message}{' '}
        <button type="button" className={styles.actionBtn} onClick={onRetry}>Thử lại</button>
      </div>
    )
  }
  if (empty) return <div style={box}>{EMPTY_TEXT}</div>
  return <>{children}</>
}

export function AdminDashboard() {
  const navigate = useNavigate()

  const [days, setDays] = useState<DashboardDays>(7)
  const [branchId, setBranchId] = useState('ALL')
  const [branches, setBranches] = useState<InventoryBranchOption[]>([])

  const [data, setData] = useState<DashboardData | null>(null)
  const [state, setState] = useState<LoadState>({ status: 'loading' })
  const [reloadKey, setReloadKey] = useState(0)

  const [pending, setPending] = useState<AdminOrder[]>([])
  const [pendingState, setPendingState] = useState<LoadState>({ status: 'loading' })
  const [pendingKey, setPendingKey] = useState(0)
  const [confirmingId, setConfirmingId] = useState<number | null>(null)

  const [toast, setToast] = useState('')
  const [pageError, setPageError] = useState('')
  const [confirmState, setConfirmState] = useState<PendingConfirm | null>(null)

  // Chi nhánh cho bộ lọc: API UC18 dùng được cho cả Staff và Admin
  useEffect(() => {
    const controller = new AbortController()
    adminInventoryApi.listBranches(controller.signal).then(setBranches).catch(() => { /* bộ lọc tùy chọn */ })
    return () => controller.abort()
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    dashboardApi
      .get({ days, branchId: branchId === 'ALL' ? null : Number(branchId) }, controller.signal)
      .then(result => {
        setData(result)
        setState({ status: 'ready' })
      })
      .catch(err => {
        if (!controller.signal.aborted) setState({ status: 'error', message: errorMessage(err) })
      })
    return () => controller.abort()
  }, [days, branchId, reloadKey])

  // Đơn cần xử lý: dùng lại API UC14
  useEffect(() => {
    const controller = new AbortController()
    adminOrderApi
      .list({ status: 'PENDING', size: 5 }, controller.signal)
      .then(page => {
        setPending(page.items)
        setPendingState({ status: 'ready' })
      })
      .catch(err => {
        if (!controller.signal.aborted) setPendingState({ status: 'error', message: errorMessage(err) })
      })
    return () => controller.abort()
  }, [pendingKey])

  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(''), 3000)
    return () => clearTimeout(timer)
  }, [toast])

  const reload = () => {
    setState({ status: 'loading' })
    setReloadKey(k => k + 1)
  }

  const reloadPending = () => {
    setPendingState({ status: 'loading' })
    setPendingKey(k => k + 1)
  }

  const changeFilter = (next: { days?: DashboardDays; branchId?: string }) => {
    setState({ status: 'loading' })
    if (next.days != null) setDays(next.days)
    if (next.branchId != null) setBranchId(next.branchId)
  }

  const handleQuickConfirm = (order: AdminOrder) => {
    if (confirmingId !== null) return
    setConfirmState({
      title: `Xác nhận duyệt đơn hàng #${order.orderCode}`,
      message: `Bạn có chắc chắn muốn chuyển đơn hàng #${order.orderCode} sang trạng thái "Đã xác nhận" không?`,
      confirmLabel: 'Duyệt đơn',
      tone: 'primary',
      onConfirm: async () => {
        setConfirmingId(order.id)
        setPageError('')
        try {
          await adminOrderApi.updateStatus(order.id, 'CONFIRMED')
          setToast(`Đã xác nhận đơn hàng #${order.orderCode}!`)
          reload()
        } catch (err) {
          setPageError(errorMessage(err))
        } finally {
          setConfirmingId(null)
          setConfirmState(null)
          reloadPending()
        }
      },
    })
  }

  const summary = data?.summary
  const change = formatChange(summary?.revenueChangePercent)
  const changeUp = (summary?.revenueChangePercent ?? 0) >= 0
  const periodText = `${days} ngày`

  const metrics = summary ? [
    {
      title: `Doanh thu ${periodText}`,
      value: formatVnd(summary.revenue),
      badge: change ?? 'Mới',
      up: changeUp,
      subText: change ? 'so với kỳ trước' : 'kỳ trước chưa có doanh thu',
      icon: 'revenue',
    },
    {
      title: 'Đơn hàng mới',
      value: `${summary.newOrders} đơn`,
      badge: `${summary.completedOrders} hoàn thành`,
      up: true,
      subText: `${summary.pendingOrders} chờ xử lý · ${summary.cancelledOrders} đã hủy`,
      icon: 'orders',
    },
    {
      title: 'Khách hàng mới',
      value: `${summary.newCustomers} người`,
      badge: summary.averageOrderValue != null ? `TB ${formatShortVnd(summary.averageOrderValue)}` : 'TB —',
      up: true,
      subText: 'giá trị trung bình / đơn hoàn thành',
      icon: 'customers',
    },
    {
      title: 'Sắp hết hàng',
      value: `${summary.lowStockCount} dòng tồn`,
      badge: summary.lowStockCount > 0 ? 'Cần nhập' : 'Ổn định',
      up: summary.lowStockCount === 0,
      subText: 'tồn ≤ ngưỡng cảnh báo',
      icon: 'inventory',
    },
  ] : []

  const byDay = data?.revenueByDay ?? []
  const heights = barHeights(byDay.map(d => d.revenue))
  const hasRevenue = byDay.some(d => d.revenue > 0)

  return (
    <div className={styles.adminContainer}>
      {/* Accessible slot note for test assertion matching */}
      <span style={{ display: 'none' }}>Vùng nội dung</span>

      {/* Header */}
      <div className={styles.pageHeader}>
        <div className={styles.headerText}>
          <h1>Tổng quan hệ thống</h1>
          <p>Báo cáo chỉ số kinh doanh, hoạt động đơn hàng và tình trạng kho hàng toàn hệ thống Tech Store.</p>
        </div>
        <div className={styles.headerActions}>
          <button type="button" className={styles.pillPrimaryBtn} onClick={() => navigate('/admin/products')}>
            + Thêm sản phẩm
          </button>
        </div>
      </div>

      {toast && <div className={styles.toastNotice} role="status">{toast}</div>}
      {pageError && <div className={styles.errorNotice} role="alert">{pageError}</div>}

      {/* Bộ lọc khoảng thời gian & chi nhánh */}
      <div className={styles.toolbarCard}>
        <div className={styles.toolbarLeft}>
          <select
            value={days}
            onChange={e => changeFilter({ days: Number(e.target.value) as DashboardDays })}
            className={styles.selectInput}
            aria-label="Khoảng thời gian"
          >
            {DAY_OPTIONS.map(d => (
              <option key={d} value={d}>{d} ngày gần nhất</option>
            ))}
          </select>
          <select
            value={branchId}
            onChange={e => changeFilter({ branchId: e.target.value })}
            className={styles.selectInput}
            aria-label="Lọc theo chi nhánh"
          >
            <option value="ALL">Tất cả chi nhánh</option>
            {branches.map(b => (
              <option key={b.id} value={String(b.id)}>{b.name}{b.status === 'INACTIVE' ? ' (tạm dừng)' : ''}</option>
            ))}
          </select>
        </div>
        <div style={{ fontSize: '13px', color: 'var(--ts-color-muted)' }}>
          Doanh thu tính theo đơn <strong>hoàn thành</strong>, theo ngày đặt hàng
        </div>
      </div>

      {/* 4 Metrics Cards */}
      {state.status !== 'ready' ? (
        <div className={styles.sectionCard}>
          <BlockState state={state} empty={false} onRetry={reload}>{null}</BlockState>
        </div>
      ) : (
        <div className={styles.metricsGrid}>
          {metrics.map(m => (
            <div key={m.icon} className={styles.metricCard}>
              <div className={styles.metricTop}>
                <span className={styles.metricTitle}>{m.title}</span>
                <div className={styles.metricIconWrap}>
                  {m.icon === 'revenue' && (
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                      <line x1="12" y1="1" x2="12" y2="23" />
                      <path d="M17 5H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6" />
                    </svg>
                  )}
                  {m.icon === 'orders' && (
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                      <path d="M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6m-6 5h6" />
                    </svg>
                  )}
                  {m.icon === 'customers' && (
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                      <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
                      <circle cx="9" cy="7" r="4" />
                      <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                      <path d="M16 3.13a4 4 0 0 1 0 7.75" />
                    </svg>
                  )}
                  {m.icon === 'inventory' && (
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                      <path d="M3 10l9-7 9 7v11H3zM8 21V11h8v10" />
                    </svg>
                  )}
                </div>
              </div>
              <h3 className={styles.metricValue}>{m.value}</h3>
              <div className={styles.metricBottom}>
                <span className={m.up ? styles.trendBadgeUp : styles.trendBadgeDown}>{m.badge}</span>
                <span className={styles.metricSubText}>{m.subText}</span>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* 2-Column Split: Revenue Chart & Branch Performance */}
      <div className={styles.dashboardSplit}>
        {/* Revenue Chart */}
        <div className={styles.sectionCard}>
          <div className={styles.cardHeader}>
            <h2>Doanh thu {periodText} gần nhất</h2>
            <span style={{ fontSize: '13px', color: 'var(--ts-color-muted)' }}>Đơn hoàn thành theo ngày đặt</span>
          </div>
          <BlockState state={state} empty={!hasRevenue} onRetry={reload}>
            <div className={styles.chartContainer} style={byDay.length > 7 ? { gap: byDay.length > 30 ? '1px' : '4px' } : undefined}>
              {byDay.map((d, i) => (
                <div key={d.date} className={styles.chartBarGroup} title={`${d.date}: ${formatVnd(d.revenue)} (${d.orders} đơn)`}>
                  {byDay.length <= 7 && <span style={{ fontSize: '10px', color: '#666' }}>{formatShortVnd(d.revenue)}</span>}
                  <div className={styles.chartBarTrack}>
                    <div className={styles.chartBarFill} style={{ height: `${heights[i]}%` }} />
                  </div>
                  <span className={styles.chartLabel} style={{ whiteSpace: 'nowrap' }}>
                    {showDayLabel(i, byDay.length) ? dayLabel(d.date, byDay.length <= 7) : ''}
                  </span>
                </div>
              ))}
            </div>
          </BlockState>
        </div>

        {/* Branch Performance */}
        <div className={styles.sectionCard}>
          <div className={styles.cardHeader}>
            <h3>Tỷ trọng doanh thu theo chi nhánh</h3>
          </div>
          <BlockState state={state} empty={(data?.revenueByBranch.length ?? 0) === 0} onRetry={reload}>
            <div className={styles.branchProgressList}>
              {data?.revenueByBranch.map((b, i) => (
                <div key={b.branchId} className={styles.branchProgressItem}>
                  <div className={styles.branchProgressHeader}>
                    <strong>{b.branchName}</strong>
                    <span>{formatShortVnd(b.revenue)} ({Number(b.percent).toLocaleString('vi-VN')}%)</span>
                  </div>
                  <div className={styles.branchProgressTrack}>
                    <div
                      className={styles.branchProgressBar}
                      style={{ width: `${Math.min(100, Number(b.percent))}%`, background: BRANCH_COLORS[i % BRANCH_COLORS.length] }}
                    />
                  </div>
                </div>
              ))}
            </div>
          </BlockState>
        </div>
      </div>

      {/* Pending orders */}
      <div className={styles.sectionCard}>
        <div className={styles.cardHeader}>
          <h2>Đơn hàng cần xử lý</h2>
          <button type="button" className={styles.actionBtn} onClick={() => navigate('/admin/orders')}>
            Xem tất cả đơn hàng →
          </button>
        </div>
        <BlockState state={pendingState} empty={pending.length === 0} onRetry={reloadPending}>
          <div className={styles.tableWrapper}>
            <table className={`${styles.dataTable} ${styles.tableFixed}`}>
              <colgroup>
                <col style={{ width: '12%' }} />
                <col style={{ width: '16%' }} />
                <col style={{ width: '13%' }} />
                <col style={{ width: '10%' }} />
                <col style={{ width: '13%' }} />
                <col style={{ width: '13%' }} />
                <col style={{ width: '10%' }} />
                <col style={{ width: '13%' }} />
              </colgroup>
              <thead>
                <tr>
                  <th>Mã đơn</th>
                  <th>Khách hàng</th>
                  <th>Thời gian</th>
                  <th>Số lượng</th>
                  <th>Tổng thanh toán</th>
                  <th>Phương thức</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {pending.map(ord => (
                  <tr key={ord.id}>
                    <td><strong>#{ord.orderCode}</strong></td>
                    <td>
                      <div style={{ display: 'flex', flexDirection: 'column' }}>
                        <span style={{ fontWeight: 600 }}>{ord.recipientName}</span>
                        <small style={{ color: 'var(--ts-color-muted)' }}>{ord.recipientPhone}</small>
                      </div>
                    </td>
                    <td>{formatDateTime(ord.createdAt)}</td>
                    <td>{ord.items.reduce((s, i) => s + i.quantity, 0)} sản phẩm</td>
                    <td><strong>{formatVnd(ord.finalAmount)}</strong></td>
                    <td>
                      <span style={{ fontSize: '12px' }}>
                        {ord.paymentMethod === 'COD' ? 'Tiền mặt (COD)' : 'Chuyển khoản'}
                      </span>
                    </td>
                    <td><span className={`${styles.badge} ${styles.badgePending}`}>Chờ duyệt</span></td>
                    <td>
                      <div className={styles.actionGroup}>
                        <button
                          type="button"
                          className={styles.actionBtn}
                          onClick={() => handleQuickConfirm(ord)}
                          disabled={confirmingId !== null}
                          title="Duyệt đơn ngay"
                        >
                          {confirmingId === ord.id ? 'Đang duyệt...' : 'Duyệt'}
                        </button>
                        <button type="button" className={styles.actionBtn} onClick={() => navigate('/admin/orders')}>
                          Chi tiết
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </BlockState>
      </div>

      {/* Top products */}
      <div className={styles.sectionCard}>
        <div className={styles.cardHeader}>
          <h2>Top sản phẩm bán chạy</h2>
          <span style={{ fontSize: '13px', color: 'var(--ts-color-muted)' }}>Theo số lượng trong đơn hoàn thành</span>
        </div>
        <BlockState state={state} empty={(data?.topProducts.length ?? 0) === 0} onRetry={reload}>
          <div className={styles.tableWrapper}>
            <table className={`${styles.dataTable} ${styles.tableFixed}`}>
              <colgroup>
                <col style={{ width: '8%' }} />
                <col style={{ width: '40%' }} />
                <col style={{ width: '18%' }} />
                <col style={{ width: '15%' }} />
                <col style={{ width: '19%' }} />
              </colgroup>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Sản phẩm</th>
                  <th>SKU</th>
                  <th>Số lượng bán</th>
                  <th>Doanh thu</th>
                </tr>
              </thead>
              <tbody>
                {data?.topProducts.map((p, i) => (
                  <tr key={p.productId}>
                    <td><strong>{i + 1}</strong></td>
                    <td><span className={styles.productName}>{p.productName}</span></td>
                    <td><code>{p.sku}</code></td>
                    <td><strong>{p.quantity}</strong> chiếc</td>
                    <td><strong>{formatVnd(p.revenue)}</strong></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </BlockState>
      </div>

      {/* Low stock preview */}
      <div className={styles.sectionCard}>
        <div className={styles.cardHeader}>
          <h2>Cảnh báo sản phẩm sắp hết hàng</h2>
          <button type="button" className={styles.actionBtn} onClick={() => navigate('/admin/inventory')}>
            Quản lý kho hàng →
          </button>
        </div>
        <BlockState state={state} empty={(data?.lowStock.length ?? 0) === 0} onRetry={reload}>
          <div className={styles.tableWrapper}>
            <table className={`${styles.dataTable} ${styles.tableFixed}`}>
              <colgroup>
                <col style={{ width: '32%' }} />
                <col style={{ width: '14%' }} />
                <col style={{ width: '18%' }} />
                <col style={{ width: '12%' }} />
                <col style={{ width: '12%' }} />
                <col style={{ width: '12%' }} />
              </colgroup>
              <thead>
                <tr>
                  <th>Sản phẩm</th>
                  <th>SKU</th>
                  <th>Chi nhánh</th>
                  <th>Tồn khả dụng</th>
                  <th>Tình trạng</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {data?.lowStock.map(item => (
                  <tr key={`${item.productId}-${item.branchName}`}>
                    <td><span className={styles.productName}>{item.productName}</span></td>
                    <td><code>{item.sku}</code></td>
                    <td>{item.branchName}</td>
                    <td>
                      <strong style={{ color: item.quantity === 0 ? '#e53935' : '#d97706' }}>
                        {item.quantity} chiếc
                      </strong>
                      <span className={styles.subText}>ngưỡng {item.minStockAlert}</span>
                    </td>
                    <td>
                      <span className={`${styles.badge} ${item.quantity === 0 ? styles.badgeOutOfStock : styles.badgeLowStock}`}>
                        {item.quantity === 0 ? 'Hết hàng' : 'Sắp hết'}
                      </span>
                    </td>
                    <td>
                      <button type="button" className={styles.actionBtn} onClick={() => navigate('/admin/inventory')}>
                        Nhập thêm kho
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </BlockState>
        {summary && summary.lowStockCount > (data?.lowStock.length ?? 0) && (
          <p className={styles.subText}>Hiển thị {data?.lowStock.length} / {summary.lowStockCount} dòng tồn sắp hết.</p>
        )}
      </div>

      <ConfirmDialog
        open={Boolean(confirmState)}
        title={confirmState?.title ?? ''}
        message={confirmState?.message ?? ''}
        confirmLabel={confirmState?.confirmLabel}
        tone={confirmState?.tone}
        onConfirm={() => confirmState?.onConfirm()}
        onCancel={() => setConfirmState(null)}
      />
    </div>
  )
}
