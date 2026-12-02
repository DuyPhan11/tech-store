import { apiFetch } from './apiClient'
import type { DashboardData, DashboardDays } from '../../features/admin/dashboard/dashboardTypes'

/** UC17 — Dashboard doanh thu (ROLE_STAFF, ADMIN kế thừa; ADR-030). Chỉ đọc. */
export const dashboardApi = {
  get(query: { days?: DashboardDays; branchId?: number | null } = {}, signal?: AbortSignal): Promise<DashboardData> {
    const params = new URLSearchParams()
    if (query.days != null) params.set('days', String(query.days))
    if (query.branchId != null) params.set('branchId', String(query.branchId))
    const qs = params.toString()
    return apiFetch<DashboardData>(`/admin/dashboard${qs ? `?${qs}` : ''}`, { signal })
  },
}
