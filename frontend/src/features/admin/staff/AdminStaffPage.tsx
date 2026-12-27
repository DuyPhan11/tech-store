import { useEffect, useState, type FormEvent } from 'react'
import { adminBranchApi } from '../../../lib/api/adminBranchApi'
import { adminStaffApi } from '../../../lib/api/adminStaffApi'
import { adminUserApi } from '../../../lib/api/adminUserApi'
import { ApiError } from '../../../lib/api/apiClient'
import { ConfirmDialog, type PendingConfirm } from '../../../components/ui/ConfirmDialog'
import { PasswordInput } from '../../../components/ui/PasswordInput'
import { useAuth } from '../../auth/AuthContext'
import type { AdminBranch } from '../branches/adminBranchTypes'
import {
  DEFAULT_PAGE_SIZE,
  STAFF_ROLE_LABELS,
  formatDate,
  validateStaffForm,
  type AdminStaff,
  type StaffRole,
  type StaffStatus,
} from './adminStaffTypes'
import styles from '../Admin.module.css'

type LoadState = { status: 'loading' } | { status: 'error'; message: string } | { status: 'ready' }

interface StaffForm {
  fullName: string
  email: string
  phone: string
  password: string
  role: StaffRole
  branchId: string
}

const emptyForm: StaffForm = { fullName: '', email: '', phone: '', password: '', role: 'STAFF', branchId: '' }

function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return err.message
  return 'Đã xảy ra lỗi không xác định. Vui lòng thử lại.'
}

export function AdminStaffPage() {
  const { user: currentUser } = useAuth()

  const [staff, setStaff] = useState<AdminStaff[]>([])
  const [branches, setBranches] = useState<AdminBranch[]>([])
  const [totalElements, setTotalElements] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loadState, setLoadState] = useState<LoadState>({ status: 'loading' })
  const [reloadKey, setReloadKey] = useState(0)

  const [search, setSearch] = useState('')
  const [query, setQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState<'ALL' | StaffRole>('ALL')
  const [branchFilter, setBranchFilter] = useState('ALL')
  const [statusFilter, setStatusFilter] = useState<'ALL' | StaffStatus>('ALL')
  const [page, setPage] = useState(0)

  const [toast, setToast] = useState('')
  const [pageError, setPageError] = useState('')
  const [pendingId, setPendingId] = useState<number | null>(null)
  const [confirmState, setConfirmState] = useState<PendingConfirm | null>(null)

  // Modal thêm / sửa: editing = null → thêm mới
  const [isModalOpen, setIsModalOpen] = useState(false)
  const [editing, setEditing] = useState<AdminStaff | null>(null)
  const [form, setForm] = useState<StaffForm>(emptyForm)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    adminBranchApi.listBranches(controller.signal)
      .then(setBranches)
      .catch(err => {
        if (!controller.signal.aborted) setPageError(errorMessage(err))
      })
    return () => controller.abort()
  }, [])

  useEffect(() => {
    const timer = setTimeout(() => {
      setQuery(search.trim())
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [search])

  useEffect(() => {
    const controller = new AbortController()
    adminStaffApi
      .list({
        q: query,
        role: roleFilter === 'ALL' ? null : roleFilter,
        branchId: branchFilter === 'ALL' ? null : Number(branchFilter),
        status: statusFilter === 'ALL' ? null : statusFilter,
        page,
        size: DEFAULT_PAGE_SIZE,
      }, controller.signal)
      .then(result => {
        setStaff(result.items)
        setTotalElements(result.totalElements)
        setTotalPages(result.totalPages)
        setLoadState({ status: 'ready' })
        if (result.items.length === 0 && page > 0 && result.totalPages > 0) setPage(result.totalPages - 1)
      })
      .catch(err => {
        if (!controller.signal.aborted) setLoadState({ status: 'error', message: errorMessage(err) })
      })
    return () => controller.abort()
  }, [query, roleFilter, branchFilter, statusFilter, page, reloadKey])

  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(''), 3500)
    return () => clearTimeout(timer)
  }, [toast])

  const reload = () => {
    setLoadState({ status: 'loading' })
    setReloadKey(k => k + 1)
  }

  const activeBranches = branches.filter(b => b.status === 'ACTIVE')

  // ---------------- Khóa / đổi vai trò: dùng lại API UC15 ----------------

  const runAction = async (target: AdminStaff, action: () => Promise<unknown>, success: string) => {
    if (pendingId !== null) return
    setPendingId(target.id)
    setPageError('')
    try {
      await action()
      setToast(success)
    } catch (err) {
      setPageError(errorMessage(err))
    } finally {
      setPendingId(null)
      reload()
    }
  }

  const handleToggleStatus = (st: AdminStaff) => {
    const next: StaffStatus = st.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE'
    const isLocking = next === 'LOCKED'
    setConfirmState({
      title: isLocking ? 'Xác nhận khóa tài khoản nhân sự' : 'Xác nhận mở khóa tài khoản',
      message: isLocking
        ? `Bạn có chắc chắn muốn tạm khóa tài khoản nhân sự "${st.fullName}" (${st.email}) không?`
        : `Bạn có chắc chắn muốn kích hoạt lại tài khoản "${st.fullName}" (${st.email}) không?`,
      confirmLabel: isLocking ? 'Khóa tài khoản' : 'Kích hoạt',
      tone: isLocking ? 'danger' : 'primary',
      onConfirm: async () => {
        setConfirmState(null)
        await runAction(st, () => adminUserApi.updateStatus(st.id, next),
          next === 'LOCKED' ? `Đã tạm khóa tài khoản ${st.email}.` : `Đã kích hoạt lại tài khoản ${st.email}.`)
      },
    })
  }

  const handleChangeRole = (st: AdminStaff) => {
    const next: StaffRole = st.role === 'STAFF' ? 'ADMIN' : 'STAFF'
    setConfirmState({
      title: 'Xác nhận đổi vai trò tài khoản',
      message: `Bạn có chắc chắn muốn đổi vai trò của "${st.fullName}" (${st.email}) thành "${STAFF_ROLE_LABELS[next]}" không?`,
      confirmLabel: 'Đổi vai trò',
      tone: 'primary',
      onConfirm: async () => {
        setConfirmState(null)
        await runAction(st, () => adminUserApi.updateRole(st.id, next),
          `Đã đổi vai trò ${st.email} thành ${STAFF_ROLE_LABELS[next]}.`)
      },
    })
  }

  // ---------------- Modal ----------------

  const openCreate = () => {
    setEditing(null)
    setForm({ ...emptyForm, branchId: activeBranches[0] ? String(activeBranches[0].id) : '' })
    setFieldErrors({})
    setFormError('')
    setPageError('')
    setIsModalOpen(true)
  }

  const openEdit = (st: AdminStaff) => {
    setEditing(st)
    setForm({
      fullName: st.fullName,
      email: st.email,
      phone: st.phone,
      password: '',
      role: st.role,
      branchId: st.branchId != null ? String(st.branchId) : '',
    })
    setFieldErrors({})
    setFormError('')
    setPageError('')
    setIsModalOpen(true)
  }

  const closeModal = () => {
    if (submitting) return
    setIsModalOpen(false)
  }

  const setField = (field: keyof StaffForm) => (value: string) => setForm(prev => ({ ...prev, [field]: value }))

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (submitting) return
    const errors = validateStaffForm(form, editing ? 'edit' : 'create')
    setFieldErrors(errors)
    setFormError('')
    if (Object.keys(errors).length > 0) return

    const branchId = form.branchId ? Number(form.branchId) : null
    setSubmitting(true)
    try {
      if (editing) {
        const saved = await adminStaffApi.update(editing.id, { fullName: form.fullName.trim(), phone: form.phone.trim(), branchId })
        setToast(`Đã cập nhật nhân viên ${saved.email}!`)
      } else {
        const saved = await adminStaffApi.create({
          fullName: form.fullName.trim(),
          email: form.email.trim().toLowerCase(),
          phone: form.phone.trim(),
          password: form.password,
          role: form.role,
          branchId,
        })
        setToast(`Đã thêm nhân viên mới ${saved.email}!`)
      }
      setIsModalOpen(false)
      reload()
    } catch (err) {
      if (err instanceof ApiError && err.errors) setFieldErrors(err.errors)
      setFormError(errorMessage(err))
    } finally {
      setSubmitting(false)
    }
  }

  // Chi nhánh có thể chọn trong form: chi nhánh ACTIVE + chi nhánh hiện tại (giữ được dù đã INACTIVE)
  const branchOptions = branches.filter(b => b.status === 'ACTIVE' || (editing && b.id === editing.branchId))

  const fieldError = (field: string) =>
    fieldErrors[field] ? <span className={styles.fieldError}>{fieldErrors[field]}</span> : null

  return (
    <div className={styles.adminContainer}>
      <span style={{ display: 'none' }}>Vùng nội dung</span>

      {/* Header */}
      <div className={styles.pageHeader}>
        <div className={styles.headerText}>
          <h1>Quản lý nhân viên & Phân quyền</h1>
          <p>Danh sách nhân viên cửa hàng, phân bổ chi nhánh công tác và quản trị vai trò hệ thống.</p>
        </div>
        <div className={styles.headerActions}>
          <button type="button" className={styles.pillPrimaryBtn} onClick={openCreate}>
            + Thêm nhân viên mới
          </button>
        </div>
      </div>

      {toast && <div className={styles.toastNotice} role="status">{toast}</div>}
      {pageError && <div className={styles.errorNotice} role="alert">{pageError}</div>}

      {/* Toolbar */}
      <div className={styles.toolbarCard}>
        <div className={styles.toolbarLeft}>
          <input
            type="text"
            placeholder="Tìm theo họ tên, email hoặc số điện thoại..."
            value={search}
            onChange={e => setSearch(e.target.value)}
            className={styles.searchInput}
          />
          <select
            value={roleFilter}
            onChange={e => { setRoleFilter(e.target.value as 'ALL' | StaffRole); setPage(0) }}
            className={styles.selectInput}
            aria-label="Lọc theo vai trò"
          >
            <option value="ALL">Tất cả vai trò</option>
            <option value="STAFF">Nhân viên</option>
            <option value="ADMIN">Quản trị viên</option>
          </select>
          <select
            value={branchFilter}
            onChange={e => { setBranchFilter(e.target.value); setPage(0) }}
            className={styles.selectInput}
            aria-label="Lọc theo chi nhánh"
          >
            <option value="ALL">Tất cả chi nhánh</option>
            {branches.map(b => (
              <option key={b.id} value={String(b.id)}>{b.name}{b.status === 'INACTIVE' ? ' (tạm dừng)' : ''}</option>
            ))}
          </select>
          <select
            value={statusFilter}
            onChange={e => { setStatusFilter(e.target.value as 'ALL' | StaffStatus); setPage(0) }}
            className={styles.selectInput}
            aria-label="Lọc theo trạng thái"
          >
            <option value="ALL">Tất cả trạng thái</option>
            <option value="ACTIVE">Đang làm việc</option>
            <option value="LOCKED">Tạm khóa</option>
          </select>
        </div>
        <div style={{ fontSize: '13px', color: 'var(--ts-color-muted)' }}>
          Hiển thị <strong>{staff.length}</strong> / {totalElements} nhân viên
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
        <table className={`${styles.dataTable} ${styles.tableFixed}`}>
          <colgroup>
            <col style={{ width: '19%' }} />
            <col style={{ width: '23%' }} />
            <col style={{ width: '13%' }} />
            <col style={{ width: '15%' }} />
            <col style={{ width: '12%' }} />
            <col style={{ width: '18%' }} />
          </colgroup>
          <thead>
            <tr>
              <th>Họ và tên</th>
              <th>Liên hệ</th>
              <th>Vai trò</th>
              <th>Chi nhánh công tác</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {loadState.status === 'loading' && (
              <tr>
                <td colSpan={6} style={{ textAlign: 'center', padding: '32px', color: 'var(--ts-color-muted)' }}>
                  Đang tải danh sách nhân viên...
                </td>
              </tr>
            )}
            {loadState.status === 'ready' && staff.length === 0 && (
              <tr>
                <td colSpan={6} style={{ textAlign: 'center', padding: '32px', color: 'var(--ts-color-muted)' }}>
                  Không có nhân viên phù hợp.
                </td>
              </tr>
            )}
            {loadState.status === 'ready' && staff.map(st => {
              const isSelf = currentUser?.id === st.id
              const busy = pendingId !== null
              return (
                <tr key={st.id}>
                  <td>
                    <strong style={{ fontSize: '14px' }}>{st.fullName}</strong>
                    {isSelf && <span className={styles.subText}>(bạn)</span>}
                    <span className={styles.subText}>Vào làm: {formatDate(st.createdAt)}</span>
                  </td>
                  <td>
                    <div className={styles.productMeta}>
                      <span>{st.email}</span>
                      <span className={styles.subText}><code>{st.phone}</code></span>
                    </div>
                  </td>
                  <td>
                    <span
                      className={styles.badge}
                      style={{
                        background: st.role === 'ADMIN' ? '#e0e7ff' : '#f5f7ff',
                        color: st.role === 'ADMIN' ? '#4338ca' : '#1e40af',
                      }}
                    >
                      {STAFF_ROLE_LABELS[st.role]}
                    </span>
                  </td>
                  <td>
                    {st.branchName ?? '—'}
                    {st.isBranchManager && <span className={styles.subText}>Quản lý chi nhánh</span>}
                  </td>
                  <td>
                    <span className={`${styles.badge} ${st.status === 'ACTIVE' ? styles.badgeActive : styles.badgeInactive}`}>
                      {st.status === 'ACTIVE' ? 'Đang làm việc' : 'Nghỉ việc / Tạm khóa'}
                    </span>
                  </td>
                  <td>
                    <div className={styles.actionGroup}>
                      <button type="button" className={styles.actionBtn} onClick={() => openEdit(st)} disabled={busy}>
                        Sửa
                      </button>
                      <button
                        type="button"
                        className={styles.actionBtn}
                        onClick={() => handleToggleStatus(st)}
                        disabled={isSelf || busy}
                        title={isSelf ? 'Không thể tự khóa tài khoản của chính mình' : undefined}
                      >
                        {pendingId === st.id ? 'Đang lưu...' : st.status === 'ACTIVE' ? 'Tạm khóa' : 'Kích hoạt'}
                      </button>
                      {!isSelf && (
                        <button type="button" className={styles.actionBtn} onClick={() => handleChangeRole(st)} disabled={busy}>
                          {st.role === 'STAFF' ? 'Nâng lên Admin' : 'Hạ xuống Staff'}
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

      {/* Modal Add / Edit Staff */}
      {isModalOpen && (
        <div className={styles.modalOverlay} onClick={closeModal}>
          <div className={styles.modalWindow} onClick={e => e.stopPropagation()}>
            <div className={styles.modalHeader}>
              <h2>{editing ? `Cập nhật nhân viên ${editing.email}` : 'Thêm tài khoản nhân viên mới'}</h2>
              <button type="button" className={styles.closeModalBtn} onClick={closeModal}>
                ✕
              </button>
            </div>
            <form onSubmit={handleSubmit} noValidate>
              <div className={styles.modalBody}>
                {formError && <div className={styles.errorNotice} role="alert">{formError}</div>}
                <div className={styles.formGroup}>
                  <label htmlFor="st-name">Họ và tên nhân viên *</label>
                  <input
                    id="st-name"
                    type="text"
                    required
                    maxLength={100}
                    placeholder="ví dụ: Nguyễn Hoàng Long"
                    value={form.fullName}
                    onChange={e => setField('fullName')(e.target.value)}
                    aria-invalid={fieldErrors.fullName ? true : undefined}
                  />
                  {fieldError('fullName')}
                </div>

                <div className={styles.formRowTwo}>
                  <div className={styles.formGroup}>
                    <label htmlFor="st-email">Email đăng nhập *</label>
                    <input
                      id="st-email"
                      type="email"
                      required
                      placeholder="name@techstore.vn"
                      value={form.email}
                      disabled={editing !== null}
                      onChange={e => setField('email')(e.target.value)}
                      aria-invalid={fieldErrors.email ? true : undefined}
                    />
                    {fieldError('email')}
                  </div>
                  <div className={styles.formGroup}>
                    <label htmlFor="st-phone">Số điện thoại *</label>
                    <input
                      id="st-phone"
                      type="tel"
                      required
                      placeholder="0901234567"
                      value={form.phone}
                      onChange={e => setField('phone')(e.target.value)}
                      aria-invalid={fieldErrors.phone ? true : undefined}
                    />
                    {fieldError('phone')}
                  </div>
                </div>

                {!editing && (
                  <div className={styles.formGroup}>
                    <label htmlFor="st-password">Mật khẩu ban đầu *</label>
                    <PasswordInput
                      id="st-password"
                      required
                      autoComplete="new-password"
                      placeholder="Ít nhất 8 ký tự, gồm cả chữ và số"
                      value={form.password}
                      onChange={e => setField('password')(e.target.value)}
                      aria-invalid={fieldErrors.password ? true : undefined}
                    />
                    {fieldError('password')}
                  </div>
                )}

                <div className={styles.formRowTwo}>
                  <div className={styles.formGroup}>
                    <label htmlFor="st-role">Vai trò hệ thống</label>
                    <select
                      id="st-role"
                      value={form.role}
                      disabled={editing !== null}
                      onChange={e => setField('role')(e.target.value)}
                    >
                      <option value="STAFF">Nhân viên (Staff)</option>
                      <option value="ADMIN">Quản trị viên (Admin)</option>
                    </select>
                    {editing && <span className={styles.subText}>Đổi vai trò bằng nút trên bảng.</span>}
                  </div>
                  <div className={styles.formGroup}>
                    <label htmlFor="st-branch">Chi nhánh làm việc {form.role === 'STAFF' ? '*' : ''}</label>
                    <select
                      id="st-branch"
                      value={form.branchId}
                      onChange={e => setField('branchId')(e.target.value)}
                      aria-invalid={fieldErrors.branchId ? true : undefined}
                    >
                      <option value="">{form.role === 'STAFF' ? '— Chọn chi nhánh —' : '— Không gắn chi nhánh —'}</option>
                      {branchOptions.map(b => (
                        <option key={b.id} value={String(b.id)}>{b.name}{b.status === 'INACTIVE' ? ' (tạm dừng)' : ''}</option>
                      ))}
                    </select>
                    {fieldError('branchId')}
                  </div>
                </div>
              </div>
              <div className={styles.modalFooter}>
                <button type="button" className={styles.actionBtn} onClick={closeModal} disabled={submitting}>
                  Hủy bỏ
                </button>
                <button type="submit" className={styles.pillPrimaryBtn} disabled={submitting}>
                  {submitting ? 'Đang lưu...' : editing ? 'Lưu thay đổi' : 'Tạo tài khoản nhân viên'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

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
