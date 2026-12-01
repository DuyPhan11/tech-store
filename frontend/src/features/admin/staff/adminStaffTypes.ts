/** UC16 — kiểu dữ liệu quản lý nhân viên (ADR-029). */

export type StaffRole = 'STAFF' | 'ADMIN'
export type StaffStatus = 'ACTIVE' | 'LOCKED'

export interface AdminStaff {
  id: number
  fullName: string
  email: string
  phone: string
  role: StaffRole
  status: StaffStatus
  branchId: number | null
  branchName: string | null
  isBranchManager: boolean
  createdAt: string
}

export interface AdminStaffPage {
  items: AdminStaff[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface StaffListQuery {
  q?: string | null
  role?: StaffRole | null
  branchId?: number | null
  status?: StaffStatus | null
  page?: number
  size?: number
}

export interface StaffCreatePayload {
  fullName: string
  email: string
  phone: string
  password: string
  role: StaffRole
  branchId: number | null
}

export interface StaffUpdatePayload {
  fullName: string
  phone: string
  branchId: number | null
}

export const STAFF_ROLE_LABELS: Record<StaffRole, string> = {
  STAFF: 'Nhân viên bán hàng (Staff)',
  ADMIN: 'Quản trị viên (Admin)',
}

export const DEFAULT_PAGE_SIZE = 20

/** Cùng quy tắc với backend (RegisterRequest / StaffCreateRequest). */
export const PHONE_PATTERN = /^(0|\+84)[0-9]{9,10}$/
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
export const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{8,100}$/

/** Kiểm tra form ở client (backend vẫn kiểm tra lại). Trả về lỗi theo trường. */
export function validateStaffForm(
  form: { fullName: string; email?: string; phone: string; password?: string; role: StaffRole; branchId: string },
  mode: 'create' | 'edit',
): Record<string, string> {
  const errors: Record<string, string> = {}
  const name = form.fullName.trim()
  if (!name) errors.fullName = 'Họ và tên không được để trống'
  else if (name.length > 100) errors.fullName = 'Họ và tên tối đa 100 ký tự'
  if (mode === 'create') {
    if (!EMAIL_PATTERN.test((form.email ?? '').trim())) errors.email = 'Địa chỉ email không đúng định dạng'
    if (!PASSWORD_PATTERN.test(form.password ?? '')) errors.password = 'Mật khẩu 8–100 ký tự, gồm cả chữ và số'
  }
  if (!PHONE_PATTERN.test(form.phone.trim())) errors.phone = 'Số điện thoại không đúng định dạng'
  if (form.role === 'STAFF' && !form.branchId) errors.branchId = 'Nhân viên (STAFF) bắt buộc phải thuộc một chi nhánh'
  return errors
}

/** ISO → "17/11/2026". */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso)
  return m ? `${m[3]}/${m[2]}/${m[1]}` : iso
}
