import { useEffect, useState } from 'react'
import { adminUserApi } from '../../../lib/api/adminUserApi'
import { ApiError } from '../../../lib/api/apiClient'
import { useAuth } from '../../auth/AuthContext'
import {
  DEFAULT_PAGE_SIZE,
  ROLE_LABELS,
  formatDate,
  userActions,
  type AdminUser,
  type UserRole,
  type UserStatus,
} from './adminUserTypes'
import styles from '../Admin.module.css'

const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' })

type LoadState = { status: 'loading' } | { status: 'error'; message: string } | { status: 'ready' }

const ROLE_BADGE: Record<UserRole, string> = {
  ADMIN: styles.badgeShipping,
  STAFF: styles.badgePending,
  CUSTOMER: styles.badgeConfirmed,
}

function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return err.message
  return 'Đã xảy ra lỗi không xác định. Vui lòng thử lại.'
}

export function AdminUsersPage() {
  const { user: currentUser } = useAuth()

  const [users, setUsers] = useState<AdminUser[]>([])
  const [totalElements, setTotalElements] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loadState, setLoadState] = useState<LoadState>({ status: 'loading' })
  const [reloadKey, setReloadKey] = useState(0)

  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [statusFilter, setStatusFilter] = useState<'ALL' | UserStatus>('ALL')
  const [roleFilter, setRoleFilter] = useState<'ALL' | UserRole>('ALL')
  const [page, setPage] = useState(0)

  const [toast, setToast] = useState('')
  const [pageError, setPageError] = useState('')
  const [pendingId, setPendingId] = useState<number | null>(null)

  useEffect(() => {
    const timer = setTimeout(() => {
      setQuery(search.trim())
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [search])

  useEffect(() => {
    const controller = new AbortController()
    adminUserApi
      .list({
        q: query,
        status: statusFilter === 'ALL' ? null : statusFilter,
        role: roleFilter === 'ALL' ? null : roleFilter,
        page,
        size: DEFAULT_PAGE_SIZE,
      }, controller.signal)
      .then(result => {
        setUsers(result.items)
        setTotalElements(result.totalElements)
        setTotalPages(result.totalPages)
        setLoadState({ status: 'ready' })
        if (result.items.length === 0 && page > 0 && result.totalPages > 0) setPage(result.totalPages - 1)
      })
      .catch(err => {
        if (!controller.signal.aborted) setLoadState({ status: 'error', message: errorMessage(err) })
      })
    return () => controller.abort()
  }, [query, statusFilter, roleFilter, page, reloadKey])

  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(''), 3500)
    return () => clearTimeout(timer)
  }, [toast])

  const reload = () => {
    setLoadState({ status: 'loading' })
    setReloadKey(k => k + 1)
  }

  const runAction = async (target: AdminUser, action: () => Promise<AdminUser>, successMsg: (u: AdminUser) => string) => {
    if (pendingId !== null) return
    setPendingId(target.id)
    setPageError('')
    try {
      const saved = await action()
      setToast(successMsg(saved))
    } catch (err) {
      setPageError(errorMessage(err))
    } finally {
      setPendingId(null)
      reload()
    }
  }

  const handleToggleLock = (u: AdminUser) => {
    const next: UserStatus = u.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE'
    void runAction(u, () => adminUserApi.updateStatus(u.id, next),
      saved => (saved.status === 'LOCKED' ? `Đã khóa tài khoản ${saved.email}.` : `Đã mở khóa tài khoản ${saved.email}.`))
  }

  const handleChangeRole = (u: AdminUser, role: 'STAFF' | 'ADMIN') => {
    void runAction(u, () => adminUserApi.updateRole(u.id, role),
      saved => `Đã đổi vai trò ${saved.email} thành ${ROLE_LABELS[saved.role]}.`)
  }

  return (
    <div className={styles.adminContainer}>
      <span style={{ display: 'none' }}>Vùng nội dung</span>

      {/* Header */}
      <div className={styles.pageHeader}>
        <div className={styles.headerText}>
          <h1>Quản lý người dùng & khách hàng (Users)</h1>
          <p>Danh sách tài khoản thành viên, lịch sử đặt hàng và kiểm soát quyền truy cập / khóa tài khoản vi phạm.</p>
        </div>
      </div>

      {toast && <div className={styles.toastNotice} role="status">{toast}</div>}
      {pageError && <div className={styles.errorNotice} role="alert">{pageError}</div>}

      {/* Filter Toolbar */}
      <div className={styles.toolbarCard}>
        <div className={styles.toolbarLeft}>
          <input
            type="text"
            placeholder="Tìm theo họ tên, email hoặc số điện thoại..."
            value={search}
            onChange={e => setSearch(e.target.value)}
            className={styles.searchInput}
            style={{ minWidth: '300px' }}
          />

          <select
            value={statusFilter}
            onChange={e => {
              setStatusFilter(e.target.value as 'ALL' | UserStatus)
              setPage(0)
            }}
            className={styles.selectInput}
            aria-label="Lọc theo trạng thái"
          >
            <option value="ALL">Tất cả trạng thái</option>
            <option value="ACTIVE">Đang hoạt động (ACTIVE)</option>
            <option value="LOCKED">Đang bị khóa (LOCKED)</option>
          </select>

          <select
            value={roleFilter}
            onChange={e => {
              setRoleFilter(e.target.value as 'ALL' | UserRole)
              setPage(0)
            }}
            className={styles.selectInput}
            aria-label="Lọc theo vai trò"
          >
            <option value="ALL">Tất cả vai trò</option>
            <option value="CUSTOMER">{ROLE_LABELS.CUSTOMER}</option>
            <option value="STAFF">{ROLE_LABELS.STAFF}</option>
            <option value="ADMIN">{ROLE_LABELS.ADMIN}</option>
          </select>
        </div>
        <div style={{ fontSize: '13px', color: 'var(--ts-color-muted)' }}>
          Hiển thị <strong>{users.length}</strong> / {totalElements} tài khoản
        </div>
      </div>

      {loadState.status === 'error' && (
        <div className={styles.errorNotice} role="alert">
          {loadState.message}{' '}
          <button type="button" className={styles.actionBtn} onClick={reload}>Thử lại</button>
        </div>
      )}

      {/* Table */}
      <div className={styles.tableWrapper}>
        <table className={styles.dataTable}>
          <thead>
            <tr>
              <th>Họ và tên</th>
              <th>Email</th>
              <th>Số điện thoại</th>
              <th>Vai trò</th>
              <th>Số đơn đã mua</th>
              <th>Tổng chi tiêu</th>
              <th>Ngày tham gia</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {loadState.status === 'loading' && (
              <tr>
                <td colSpan={9} style={{ textAlign: 'center', padding: '32px', color: 'var(--ts-color-muted)' }}>
                  Đang tải danh sách tài khoản...
                </td>
              </tr>
            )}
            {loadState.status === 'ready' && users.length === 0 && (
              <tr>
                <td colSpan={9} style={{ textAlign: 'center', padding: '32px', color: 'var(--ts-color-muted)' }}>
                  Không có tài khoản phù hợp.
                </td>
              </tr>
            )}
            {loadState.status === 'ready' && users.map(u => {
              const { canToggleLock, roleTarget } = userActions(u, currentUser?.id)
              const isSelf = currentUser?.id === u.id
              const busy = pendingId !== null
              return (
                <tr key={u.id}>
                  <td>
                    <strong style={{ fontSize: '14px' }}>{u.fullName}</strong>
                    {isSelf && <span className={styles.subText}>(bạn)</span>}
                  </td>
                  <td>{u.email}</td>
                  <td><code>{u.phone}</code></td>
                  <td>
                    <span className={`${styles.badge} ${ROLE_BADGE[u.role] ?? ''}`}>{ROLE_LABELS[u.role] ?? u.role}</span>
                  </td>
                  <td><strong>{u.orderCount}</strong> đơn</td>
                  <td><strong>{currency.format(u.totalSpent)}</strong></td>
                  <td>{formatDate(u.createdAt)}</td>
                  <td>
                    <span className={`${styles.badge} ${u.status === 'ACTIVE' ? styles.badgeActive : styles.badgeLocked}`}>
                      {u.status === 'ACTIVE' ? 'Hoạt động' : 'Đã bị khóa'}
                    </span>
                  </td>
                  <td>
                    <div className={styles.actionGroup}>
                      <button
                        type="button"
                        className={u.status === 'ACTIVE' ? styles.actionBtnDanger : styles.actionBtn}
                        onClick={() => handleToggleLock(u)}
                        disabled={!canToggleLock || busy}
                        title={isSelf ? 'Không thể tự khóa tài khoản của chính mình' : undefined}
                      >
                        {pendingId === u.id ? 'Đang lưu...' : u.status === 'ACTIVE' ? 'Khóa tài khoản' : 'Mở khóa'}
                      </button>
                      {roleTarget && (
                        <button
                          type="button"
                          className={styles.actionBtn}
                          onClick={() => handleChangeRole(u, roleTarget)}
                          disabled={busy}
                        >
                          {roleTarget === 'ADMIN' ? 'Nâng lên Admin' : 'Hạ xuống Staff'}
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      {/* Pagination */}
      {totalPages > 1 && (
        <div className={styles.toolbarCard} style={{ justifyContent: 'center', gap: '12px' }}>
          <button
            type="button"
            className={styles.actionBtn}
            onClick={() => setPage(p => Math.max(0, p - 1))}
            disabled={page === 0 || loadState.status === 'loading'}
          >
            ‹ Trước
          </button>
          <span style={{ fontSize: '13px' }}>
            Trang <strong>{page + 1}</strong> / {totalPages}
          </span>
          <button
            type="button"
            className={styles.actionBtn}
            onClick={() => setPage(p => Math.min(totalPages - 1, p + 1))}
            disabled={page >= totalPages - 1 || loadState.status === 'loading'}
          >
            Sau ›
          </button>
        </div>
      )}
    </div>
  )
}
