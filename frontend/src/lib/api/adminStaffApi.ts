import { apiFetch } from './apiClient'
import type {
  AdminStaff,
  AdminStaffPage,
  StaffCreatePayload,
  StaffListQuery,
  StaffUpdatePayload,
} from '../../features/admin/staff/adminStaffTypes'

/**
 * UC16 — API quản lý nhân viên (chỉ ROLE_ADMIN; ADR-029). Không có DELETE.
 * Khóa/mở khóa và đổi vai trò dùng adminUserApi (UC15).
 */
export const adminStaffApi = {
  list(query: StaffListQuery = {}, signal?: AbortSignal): Promise<AdminStaffPage> {
    const params = new URLSearchParams()
    const q = query.q?.trim()
    if (q) params.set('q', q)
    if (query.role) params.set('role', query.role)
    if (query.branchId != null) params.set('branchId', String(query.branchId))
    if (query.status) params.set('status', query.status)
    if (query.page != null && query.page > 0) params.set('page', String(query.page))
    if (query.size != null) params.set('size', String(query.size))
    const qs = params.toString()
    return apiFetch<AdminStaffPage>(`/admin/staff${qs ? `?${qs}` : ''}`, { signal })
  },

  get(id: number, signal?: AbortSignal): Promise<AdminStaff> {
    return apiFetch<AdminStaff>(`/admin/staff/${id}`, { signal })
  },

  create(payload: StaffCreatePayload): Promise<AdminStaff> {
    return apiFetch<AdminStaff>('/admin/staff', { method: 'POST', body: JSON.stringify(payload) })
  },

  update(id: number, payload: StaffUpdatePayload): Promise<AdminStaff> {
    return apiFetch<AdminStaff>(`/admin/staff/${id}`, { method: 'PUT', body: JSON.stringify(payload) })
  },
}
