/** UC15 — kiểu dữ liệu quản trị người dùng & vai trò (ADR-028). */

export type UserRole = 'CUSTOMER' | 'STAFF' | 'ADMIN'
export type UserStatus = 'ACTIVE' | 'LOCKED'

export interface AdminUser {
  id: number
  fullName: string
  email: string
  phone: string
  avatarUrl: string | null
  role: UserRole
  status: UserStatus
  createdAt: string
  orderCount: number
  totalSpent: number
}

export interface AdminUserPage {
  items: AdminUser[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AdminUserListQuery {
  q?: string | null
  role?: UserRole | null
  status?: UserStatus | null
  page?: number
  size?: number
}

export const ROLE_LABELS: Record<UserRole, string> = {
  CUSTOMER: 'Khách hàng',
  STAFF: 'Nhân viên',
  ADMIN: 'Quản trị viên',
}

export const DEFAULT_PAGE_SIZE = 20

/** Hành động được phép trên một dòng (giao diện); backend vẫn kiểm tra lại toàn bộ quy tắc. */
export function userActions(target: Pick<AdminUser, 'id' | 'role' | 'status'>, currentUserId: number | null | undefined): {
  canToggleLock: boolean
  roleTarget: 'STAFF' | 'ADMIN' | null
} {
  const isSelf = currentUserId != null && target.id === currentUserId
  if (isSelf) return { canToggleLock: false, roleTarget: null }
  const roleTarget = target.role === 'STAFF' ? 'ADMIN' : target.role === 'ADMIN' ? 'STAFF' : null
  return { canToggleLock: true, roleTarget }
}

/** ISO → "22/11/2026" (ngày tham gia). */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso)
  return m ? `${m[3]}/${m[2]}/${m[1]}` : iso
}
