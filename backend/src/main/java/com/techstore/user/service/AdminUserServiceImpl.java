package com.techstore.user.service;

import com.techstore.common.audit.AuditLogService;
import com.techstore.common.exception.CatalogResourceNotFoundException;
import com.techstore.common.exception.UserManagementConflictException;
import com.techstore.order.entity.OrderStatus;
import com.techstore.order.repository.OrderRepository;
import com.techstore.product.entity.Branch;
import com.techstore.product.repository.BranchRepository;
import com.techstore.user.dto.admin.AdminUserPageResponse;
import com.techstore.user.dto.admin.AdminUserResponse;
import com.techstore.user.entity.Role;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.RoleRepository;
import com.techstore.user.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * UC15 — Quản trị người dùng & vai trò (ADR-028).
 * Mọi thao tác ghi: khóa dòng roles(ROLE_ADMIN) làm khóa tuần tự → khóa user đích → kiểm tra quy tắc → ghi + audit.
 */
@Service
public class AdminUserServiceImpl implements AdminUserService {

    static final String ROLE_ADMIN = "ROLE_ADMIN";
    static final String ROLE_STAFF = "ROLE_STAFF";
    static final String ROLE_CUSTOMER = "ROLE_CUSTOMER";

    private static final int MAX_PAGE_SIZE = 100;
    private static final List<String> ROLE_PRIORITY = List.of(ROLE_ADMIN, ROLE_STAFF, ROLE_CUSTOMER);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final OrderRepository orderRepository;
    private final AuditLogService auditLogService;
    private final BranchRepository branchRepository;

    public AdminUserServiceImpl(UserRepository userRepository, RoleRepository roleRepository,
                                OrderRepository orderRepository, AuditLogService auditLogService,
                                BranchRepository branchRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.orderRepository = orderRepository;
        this.auditLogService = auditLogService;
        this.branchRepository = branchRepository;
    }

    // ===================== Đọc =====================

    @Override
    @Transactional(readOnly = true)
    public AdminUserPageResponse list(String keyword, String role, String status, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Số trang phải từ 0 trở lên");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Kích thước trang phải từ 1 đến " + MAX_PAGE_SIZE);
        }
        String roleName = parseFilterRole(role);
        UserStatus statusFilter = parseStatus(status, true);
        String pattern = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";

        Page<User> result = userRepository.searchForAdmin(pattern, roleName, statusFilter,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));

        Map<Long, Object[]> stats = loadStats(result.getContent().stream().map(User::getId).toList());
        return new AdminUserPageResponse(
                result.getContent().stream().map(u -> toResponse(u, stats.get(u.getId()))).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserResponse get(Long id) {
        User user = userRepository.findById(id).orElseThrow(() -> notFound(id));
        return toResponse(user, loadStats(List.of(id)).get(id));
    }

    // ===================== Ghi =====================

    @Override
    @Transactional
    public AdminUserResponse updateStatus(Long actorUserId, Long targetId, String status) {
        UserStatus target = parseStatus(status, false);
        lockAdminMutex();
        User user = userRepository.findByIdForUpdate(targetId).orElseThrow(() -> notFound(targetId));
        UserStatus from = user.getStatus();
        if (from == target) {
            return toResponse(user, loadStats(List.of(targetId)).get(targetId)); // không đổi, không audit
        }
        if (user.getId().equals(actorUserId)) {
            throw new UserManagementConflictException("Bạn không thể tự khóa hoặc mở khóa tài khoản của chính mình");
        }
        if (target == UserStatus.LOCKED && hasRole(user, ROLE_ADMIN) && from == UserStatus.ACTIVE
                && userRepository.countByRoleNameAndStatus(ROLE_ADMIN, UserStatus.ACTIVE) <= 1) {
            throw new UserManagementConflictException("Không thể khóa quản trị viên đang hoạt động cuối cùng của hệ thống");
        }

        user.setStatus(target);
        User saved = userRepository.saveAndFlush(user);

        // UC16 (ADR-029): khóa người đang làm quản lý chi nhánh → gỡ quản lý cùng transaction (khóa user → chi nhánh)
        List<Long> clearedBranches = new java.util.ArrayList<>();
        if (target == UserStatus.LOCKED) {
            for (Branch managed : branchRepository.findByManagerIdForUpdate(saved.getId())) {
                managed.setManagerId(null);
                branchRepository.save(managed);
                clearedBranches.add(managed.getId());
            }
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("email", saved.getEmail());
        details.put("role", displayRole(saved));
        details.put("fromStatus", from.name());
        details.put("toStatus", target.name());
        if (!clearedBranches.isEmpty()) {
            details.put("clearedManagerOfBranchIds", clearedBranches);
        }
        auditLogService.record(actorUserId, target == UserStatus.LOCKED ? "USER_LOCKED" : "USER_UNLOCKED",
                "users", saved.getId(), details);
        return toResponse(saved, loadStats(List.of(targetId)).get(targetId));
    }

    @Override
    @Transactional
    public AdminUserResponse updateRole(Long actorUserId, Long targetId, String role) {
        String targetRoleName = parseAssignableRole(role);
        Role adminRole = lockAdminMutex();
        User user = userRepository.findByIdForUpdate(targetId).orElseThrow(() -> notFound(targetId));

        Set<Role> roles = user.getRoles();
        if (roles.size() == 1 && hasRole(user, targetRoleName)) {
            return toResponse(user, loadStats(List.of(targetId)).get(targetId)); // không đổi, không audit
        }
        if (user.getId().equals(actorUserId)) {
            throw new UserManagementConflictException("Bạn không thể tự thay đổi vai trò của chính mình");
        }
        if (roles.size() != 1) {
            throw new UserManagementConflictException("Tài khoản có " + roles.size()
                    + " vai trò (dữ liệu bất thường) — cần xử lý thủ công, không thể đổi vai trò tự động");
        }
        if (hasRole(user, ROLE_CUSTOMER)) {
            throw new UserManagementConflictException("Không thể đổi vai trò tài khoản khách hàng; chỉ đổi giữa Nhân viên và Quản trị viên");
        }
        String fromRole = displayRole(user);
        // UC16 (ADR-029): STAFF bắt buộc có chi nhánh → hạ ADMIN xuống STAFF khi chưa gán chi nhánh bị chặn
        if (ROLE_STAFF.equals(targetRoleName) && user.getBranchId() == null) {
            throw new UserManagementConflictException("Tài khoản chưa thuộc chi nhánh nào — cần gán chi nhánh trước khi chuyển sang Nhân viên");
        }
        if (ROLE_STAFF.equals(targetRoleName) && hasRole(user, ROLE_ADMIN) && user.getStatus() == UserStatus.ACTIVE
                && userRepository.countByRoleNameAndStatus(ROLE_ADMIN, UserStatus.ACTIVE) <= 1) {
            throw new UserManagementConflictException("Không thể hạ quyền quản trị viên đang hoạt động cuối cùng của hệ thống");
        }

        Role newRole = ROLE_ADMIN.equals(targetRoleName) ? adminRole
                : roleRepository.findByName(targetRoleName).orElseThrow(() -> new IllegalStateException("Thiếu vai trò " + targetRoleName));
        user.setRoles(new java.util.HashSet<>(Set.of(newRole)));
        User saved = userRepository.saveAndFlush(user);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("email", saved.getEmail());
        details.put("fromRole", fromRole);
        details.put("toRole", displayRole(saved));
        auditLogService.record(actorUserId, "USER_ROLE_CHANGED", "users", saved.getId(), details);
        return toResponse(saved, loadStats(List.of(targetId)).get(targetId));
    }

    // ===================== Helpers =====================

    /** Khóa tuần tự: dòng roles(ROLE_ADMIN), luôn là câu lệnh đầu tiên của transaction ghi (ADR-028). */
    private Role lockAdminMutex() {
        return roleRepository.findByNameForUpdate(ROLE_ADMIN)
                .orElseThrow(() -> new IllegalStateException("Thiếu vai trò ROLE_ADMIN trong hệ thống"));
    }

    private Map<Long, Object[]> loadStats(List<Long> userIds) {
        Map<Long, Object[]> map = new HashMap<>();
        if (userIds.isEmpty()) {
            return map;
        }
        for (Object[] row : orderRepository.statsByUserIds(userIds, OrderStatus.COMPLETED)) {
            map.put((Long) row[0], row);
        }
        return map;
    }

    private AdminUserResponse toResponse(User u, Object[] stats) {
        long orderCount = stats == null ? 0 : ((Number) stats[1]).longValue();
        BigDecimal totalSpent = stats == null || stats[2] == null ? BigDecimal.ZERO : new BigDecimal(stats[2].toString());
        return new AdminUserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(), u.getAvatarUrl(),
                displayRole(u), u.getStatus().name(), u.getCreatedAt(), orderCount,
                totalSpent.setScale(2, java.math.RoundingMode.HALF_UP));
    }

    /** Role cao nhất, bỏ tiền tố ROLE_ (ADMIN > STAFF > CUSTOMER). */
    static String displayRole(User u) {
        for (String name : ROLE_PRIORITY) {
            if (hasRole(u, name)) {
                return name.substring("ROLE_".length());
            }
        }
        return null;
    }

    private static boolean hasRole(User u, String roleName) {
        return u.getRoles().stream().anyMatch(r -> roleName.equals(r.getName()));
    }

    private static String parseFilterRole(String role) {
        if (role == null || role.isBlank()) {
            return null;
        }
        String r = role.trim().toUpperCase(Locale.ROOT);
        if (!List.of("CUSTOMER", "STAFF", "ADMIN").contains(r)) {
            throw new IllegalArgumentException("Vai trò lọc không hợp lệ (chấp nhận: CUSTOMER, STAFF, ADMIN)");
        }
        return "ROLE_" + r;
    }

    private static String parseAssignableRole(String role) {
        String r = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!List.of("STAFF", "ADMIN").contains(r)) {
            throw new IllegalArgumentException("Vai trò phải là STAFF hoặc ADMIN");
        }
        return "ROLE_" + r;
    }

    private static UserStatus parseStatus(String status, boolean optional) {
        if (status == null || status.isBlank()) {
            if (optional) {
                return null;
            }
            throw new IllegalArgumentException("Vui lòng chọn trạng thái");
        }
        try {
            return UserStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ (chấp nhận: ACTIVE, LOCKED)");
        }
    }

    private static CatalogResourceNotFoundException notFound(Long id) {
        return new CatalogResourceNotFoundException("Không tìm thấy người dùng với ID: " + id);
    }
}
