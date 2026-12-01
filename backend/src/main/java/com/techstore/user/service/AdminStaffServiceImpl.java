package com.techstore.user.service;

import com.techstore.common.audit.AuditLogService;
import com.techstore.common.exception.CatalogResourceNotFoundException;
import com.techstore.common.exception.DuplicateResourceException;
import com.techstore.common.exception.UserManagementConflictException;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.repository.BranchRepository;
import com.techstore.user.dto.staff.StaffCreateRequest;
import com.techstore.user.dto.staff.StaffPageResponse;
import com.techstore.user.dto.staff.StaffResponse;
import com.techstore.user.dto.staff.StaffUpdateRequest;
import com.techstore.user.entity.Role;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.RoleRepository;
import com.techstore.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * UC16 — Quản lý nhân viên (ADR-029). Thứ tự khóa: user → chi nhánh (khớp UC15: roles(ROLE_ADMIN) → user → chi nhánh).
 * Mật khẩu chỉ được băm BCrypt; không trả về, không ghi audit/log.
 */
@Service
public class AdminStaffServiceImpl implements AdminStaffService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final List<String> STAFF_ROLES = List.of(AdminUserServiceImpl.ROLE_STAFF, AdminUserServiceImpl.ROLE_ADMIN);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final BranchRepository branchRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public AdminStaffServiceImpl(UserRepository userRepository, RoleRepository roleRepository,
                                 BranchRepository branchRepository, PasswordEncoder passwordEncoder,
                                 AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.branchRepository = branchRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    // ===================== Đọc =====================

    @Override
    @Transactional(readOnly = true)
    public StaffPageResponse list(String keyword, String role, Long branchId, String status, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Số trang phải từ 0 trở lên");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Kích thước trang phải từ 1 đến " + MAX_PAGE_SIZE);
        }
        List<String> roleNames = STAFF_ROLES;
        if (role != null && !role.isBlank()) {
            roleNames = List.of(parseRole(role));
        }
        UserStatus statusFilter = null;
        if (status != null && !status.isBlank()) {
            try {
                statusFilter = UserStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Trạng thái không hợp lệ (chấp nhận: ACTIVE, LOCKED)");
            }
        }
        String pattern = keyword == null || keyword.isBlank() ? null : "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";

        Page<User> result = userRepository.searchStaff(roleNames, pattern, branchId, statusFilter,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        Map<Long, Branch> branches = new HashMap<>();
        branchRepository.findAllById(result.getContent().stream().map(User::getBranchId).filter(Objects::nonNull).toList())
                .forEach(b -> branches.put(b.getId(), b));
        return new StaffPageResponse(
                result.getContent().stream().map(u -> toResponse(u, branches.get(u.getBranchId()))).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public StaffResponse get(Long id) {
        User user = userRepository.findById(id).filter(AdminStaffServiceImpl::isStaffAccount).orElseThrow(() -> notFound(id));
        return toResponse(user);
    }

    // ===================== Ghi =====================

    @Override
    @Transactional
    public StaffResponse create(Long actorUserId, StaffCreateRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String phone = request.phone().trim();
        String roleName = parseRole(request.role());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Email " + email + " đã được sử dụng bởi một tài khoản khác");
        }
        if (userRepository.existsByPhone(phone)) {
            throw new DuplicateResourceException("Số điện thoại " + phone + " đã được sử dụng bởi một tài khoản khác");
        }
        Branch branch = resolveBranchForAssignment(roleName, request.branchId(), null);

        User user = new User();
        user.setEmail(email);
        user.setPhone(phone);
        user.setFullName(request.fullName().trim());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setStatus(UserStatus.ACTIVE);
        user.setBranchId(branch != null ? branch.getId() : null);
        Role role = roleRepository.findByName(roleName).orElseThrow(() -> new IllegalStateException("Thiếu vai trò " + roleName));
        user.setRoles(new HashSet<>(Set.of(role)));

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            // Tạo trùng đồng thời: hai request cùng qua bước kiểm tra, ràng buộc UNIQUE chặn bên sau → 409
            throw new DuplicateResourceException("Email hoặc số điện thoại đã được sử dụng bởi một tài khoản khác");
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("email", saved.getEmail());
        details.put("fullName", saved.getFullName());
        details.put("phone", saved.getPhone());
        details.put("role", AdminUserServiceImpl.displayRole(saved));
        details.put("branchId", saved.getBranchId());
        auditLogService.record(actorUserId, "STAFF_CREATED", "users", saved.getId(), details);
        return toResponse(saved, branch);
    }

    @Override
    @Transactional
    public StaffResponse update(Long actorUserId, Long id, StaffUpdateRequest request) {
        User user = userRepository.findByIdForUpdate(id).filter(AdminStaffServiceImpl::isStaffAccount)
                .orElseThrow(() -> notFound(id));
        String fullName = request.fullName().trim();
        String phone = request.phone().trim();
        if (!phone.equals(user.getPhone()) && userRepository.existsByPhone(phone)) {
            throw new DuplicateResourceException("Số điện thoại " + phone + " đã được sử dụng bởi một tài khoản khác");
        }
        String roleName = hasRole(user, AdminUserServiceImpl.ROLE_ADMIN) ? AdminUserServiceImpl.ROLE_ADMIN : AdminUserServiceImpl.ROLE_STAFF;
        Branch branch = resolveBranchForAssignment(roleName, request.branchId(), user.getBranchId());

        Map<String, Object> before = snapshot(user);
        Long oldBranchId = user.getBranchId();
        Long newBranchId = branch != null ? branch.getId() : null;

        user.setFullName(fullName);
        user.setPhone(phone);
        user.setBranchId(newBranchId);

        List<Long> clearedBranches = new ArrayList<>();
        if (!Objects.equals(oldBranchId, newBranchId)) {
            // Đang làm quản lý chi nhánh khác chi nhánh mới → gỡ quản lý cùng transaction (khóa user → chi nhánh)
            for (Branch managed : branchRepository.findByManagerIdForUpdate(user.getId())) {
                if (!managed.getId().equals(newBranchId)) {
                    managed.setManagerId(null);
                    branchRepository.save(managed);
                    clearedBranches.add(managed.getId());
                }
            }
        }

        Map<String, Object> after = snapshot(user);
        if (before.equals(after)) {
            return toResponse(user, branch); // không đổi gì → không audit
        }
        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("Số điện thoại đã được sử dụng bởi một tài khoản khác");
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("email", saved.getEmail());
        details.put("before", before);
        details.put("after", after);
        if (!clearedBranches.isEmpty()) {
            details.put("clearedManagerOfBranchIds", clearedBranches);
        }
        auditLogService.record(actorUserId, "STAFF_UPDATED", "users", saved.getId(), details);
        return toResponse(saved, branch);
    }

    // ===================== Helpers =====================

    /**
     * STAFF bắt buộc có chi nhánh; ADMIN có thể null. Chi nhánh mới phải tồn tại (404) và ACTIVE (409);
     * giữ nguyên chi nhánh hiện tại thì cho phép dù đã INACTIVE. Khóa dòng chi nhánh (sau khi đã khóa user).
     */
    private Branch resolveBranchForAssignment(String roleName, Long branchId, Long currentBranchId) {
        if (branchId == null) {
            if (AdminUserServiceImpl.ROLE_STAFF.equals(roleName)) {
                throw new IllegalArgumentException("Nhân viên (STAFF) bắt buộc phải thuộc một chi nhánh");
            }
            return null;
        }
        Branch branch = branchRepository.findByIdForUpdate(branchId)
                .orElseThrow(() -> new CatalogResourceNotFoundException("Không tìm thấy chi nhánh: " + branchId));
        if (branch.getStatus() != ActiveStatus.ACTIVE && !branchId.equals(currentBranchId)) {
            throw new UserManagementConflictException("Chi nhánh " + branch.getName() + " đang ngừng hoạt động, không thể gán nhân viên");
        }
        return branch;
    }

    private static Map<String, Object> snapshot(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fullName", u.getFullName());
        m.put("phone", u.getPhone());
        m.put("branchId", u.getBranchId());
        return m;
    }

    private StaffResponse toResponse(User u) {
        Branch branch = u.getBranchId() == null ? null : branchRepository.findById(u.getBranchId()).orElse(null);
        return toResponse(u, branch);
    }

    private static StaffResponse toResponse(User u, Branch branch) {
        boolean manager = branch != null && u.getId() != null && u.getId().equals(branch.getManagerId());
        return new StaffResponse(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                AdminUserServiceImpl.displayRole(u), u.getStatus().name(), u.getBranchId(),
                branch != null ? branch.getName() : null, manager, u.getCreatedAt());
    }

    static boolean isStaffAccount(User u) {
        return hasRole(u, AdminUserServiceImpl.ROLE_STAFF) || hasRole(u, AdminUserServiceImpl.ROLE_ADMIN);
    }

    private static boolean hasRole(User u, String roleName) {
        return u.getRoles().stream().anyMatch(r -> roleName.equals(r.getName()));
    }

    private static String parseRole(String role) {
        String r = role == null ? "" : role.trim().toUpperCase(Locale.ROOT);
        if (!List.of("STAFF", "ADMIN").contains(r)) {
            throw new IllegalArgumentException("Vai trò phải là STAFF hoặc ADMIN");
        }
        return "ROLE_" + r;
    }

    private static CatalogResourceNotFoundException notFound(Long id) {
        return new CatalogResourceNotFoundException("Không tìm thấy nhân viên với ID: " + id);
    }
}
