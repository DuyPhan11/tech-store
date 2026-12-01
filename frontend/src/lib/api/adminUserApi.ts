import { apiFetch } from './apiClient'
import type {
  AdminUser,
  AdminUserListQuery,
  AdminUserPage,
  UserStatus,
} from '../../features/admin/users/adminUserTypes'

/** UC15 — API quản trị người dùng & vai trò (chỉ ROLE_ADMIN; ADR-028). Không có DELETE. */
export const adminUserApi = {
  list(query: AdminUserListQuery = {}, signal?: AbortSignal): Promise<AdminUserPage> {
    const params = new URLSearchParams()
    const q = query.q?.trim()
    if (q) params.set('q', q)
    if (query.role) params.set('role', query.role)
    if (query.status) params.set('status', query.status)
    if (query.page != null && query.page > 0) params.set('page', String(query.page))
    if (query.size != null) params.set('size', String(query.size))
    const qs = params.toString()
    return apiFetch<AdminUserPage>(`/admin/users${qs ? `?${qs}` : ''}`, { signal })
  },

  get(id: number, signal?: AbortSignal): Promise<AdminUser> {
    return apiFetch<AdminUser>(`/admin/users/${id}`, { signal })
  },

  updateStatus(id: number, status: UserStatus): Promise<AdminUser> {
    return apiFetch<AdminUser>(`/admin/users/${id}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status }),
    })
  },

  updateRole(id: number, role: 'STAFF' | 'ADMIN'): Promise<AdminUser> {
    return apiFetch<AdminUser>(`/admin/users/${id}/role`, {
      method: 'PUT',
      body: JSON.stringify({ role }),
    })
  },
}
