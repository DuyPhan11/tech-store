package com.techstore.product.service;

import com.techstore.common.audit.AuditLogService;
import com.techstore.common.exception.BranchHasOpenOrdersException;
import com.techstore.common.exception.DuplicateResourceException;
import com.techstore.common.exception.UserManagementConflictException;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
import com.techstore.common.exception.CatalogResourceNotFoundException;
import com.techstore.order.entity.OrderStatus;
import com.techstore.order.repository.OrderRepository;
import com.techstore.product.dto.admin.AdminBranchRequest;
import com.techstore.product.dto.admin.AdminBranchResponse;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.repository.BranchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Luồng theo sequence UC19: khóa chi nhánh (PESSIMISTIC_WRITE) → kiểm tra dữ liệu →
 * nếu ngừng hoạt động thì kiểm tra đơn chưa kết thúc → lưu.
 */
@Service
@Transactional
public class AdminBranchServiceImpl implements AdminBranchService {

    private static final Logger log = LoggerFactory.getLogger(AdminBranchServiceImpl.class);

    /** Đơn chưa kết thúc (BUSINESS_RULES §5): chi nhánh còn các đơn này không được vô hiệu hóa. */
    static final Set<OrderStatus> OPEN_ORDER_STATUSES =
            EnumSet.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.SHIPPING);

    private final BranchRepository branchRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    public AdminBranchServiceImpl(BranchRepository branchRepository, OrderRepository orderRepository,
                                  UserRepository userRepository, AuditLogService auditLogService) {
        this.branchRepository = branchRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminBranchResponse> listBranches() {
        List<Branch> branches = branchRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        Map<Long, String> managerNames = new HashMap<>();
        userRepository.findAllById(branches.stream().map(Branch::getManagerId).filter(Objects::nonNull).toList())
                .forEach(u -> managerNames.put(u.getId(), u.getFullName()));
        return branches.stream().map(b -> toResponse(b, managerNames.get(b.getManagerId()))).toList();
    }

    /**
     * UC16 (ADR-029): người quản lý phải là STAFF/ADMIN ACTIVE thuộc đúng chi nhánh (→ 409).
     * Thứ tự khóa user → chi nhánh (khớp AdminStaffService / AdminUserService). Ghi audit BRANCH_MANAGER_CHANGED.
     */
    @Override
    public AdminBranchResponse setManager(Long actorUserId, Long branchId, Long managerId) {
        User manager = null;
        if (managerId != null) {
            manager = userRepository.findByIdForUpdate(managerId)
                    .orElseThrow(() -> new CatalogResourceNotFoundException("Không tìm thấy người dùng: " + managerId));
        }
        Branch branch = lockBranch(branchId);
        if (manager != null) {
            boolean staffAccount = manager.getRoles().stream()
                    .anyMatch(r -> "ROLE_STAFF".equals(r.getName()) || "ROLE_ADMIN".equals(r.getName()));
            if (!staffAccount) {
                throw new UserManagementConflictException("Chỉ nhân viên hoặc quản trị viên mới có thể làm quản lý chi nhánh");
            }
            if (manager.getStatus() != UserStatus.ACTIVE) {
                throw new UserManagementConflictException("Tài khoản " + manager.getEmail() + " đang bị khóa, không thể làm quản lý chi nhánh");
            }
            if (!branchId.equals(manager.getBranchId())) {
                throw new UserManagementConflictException("Nhân viên " + manager.getFullName()
                        + " không thuộc chi nhánh " + branch.getName() + "; hãy gán nhân viên vào chi nhánh trước");
            }
        }
        Long from = branch.getManagerId();
        if (Objects.equals(from, managerId)) {
            return toResponse(branch, manager != null ? manager.getFullName() : null); // không đổi → không audit
        }
        branch.setManagerId(managerId);
        Branch saved = branchRepository.saveAndFlush(branch);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("branchName", saved.getName());
        details.put("fromManagerId", from);
        details.put("toManagerId", managerId);
        auditLogService.record(actorUserId, "BRANCH_MANAGER_CHANGED", "branches", saved.getId(), details);
        log.info("Admin đổi quản lý chi nhánh: id={}, managerId={}", saved.getId(), managerId);
        return toResponse(saved, manager != null ? manager.getFullName() : null);
    }

    @Override
    public AdminBranchResponse createBranch(AdminBranchRequest request) {
        String normalizedName = request.name().trim();
        if (branchRepository.existsByNameIgnoreCase(normalizedName)) {
            throw duplicateName(normalizedName);
        }
        Branch branch = new Branch();
        apply(branch, request);
        branch.setStatus(ActiveStatus.ACTIVE);
        Branch saved = saveBranchSafely(branch, normalizedName);
        log.info("Admin tạo chi nhánh: id={}, name={}", saved.getId(), saved.getName());
        return toResponse(saved);
    }

    @Override
    public AdminBranchResponse updateBranch(Long id, AdminBranchRequest request) {
        Branch branch = lockBranch(id);
        String normalizedName = request.name().trim();
        if (branchRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw duplicateName(normalizedName);
        }
        apply(branch, request);
        Branch saved = saveBranchSafely(branch, normalizedName);
        log.info("Admin cập nhật chi nhánh: id={}", saved.getId());
        return toResponse(saved);
    }

    private Branch saveBranchSafely(Branch branch, String normalizedName) {
        try {
            return branchRepository.saveAndFlush(branch);
        } catch (DataIntegrityViolationException ex) {
            throw duplicateName(normalizedName);
        }
    }

    private static DuplicateResourceException duplicateName(String name) {
        return new DuplicateResourceException("Tên chi nhánh đã tồn tại: " + name);
    }

    @Override
    public AdminBranchResponse updateStatus(Long id, String status) {
        ActiveStatus target = parseStatus(status);
        Branch branch = lockBranch(id);
        if (target == ActiveStatus.INACTIVE && branch.getStatus() != ActiveStatus.INACTIVE) {
            long openOrders = orderRepository.countByBranchIdAndStatusIn(id, OPEN_ORDER_STATUSES);
            if (openOrders > 0) {
                throw new BranchHasOpenOrdersException("Chi nhánh còn " + openOrders
                        + " đơn hàng chưa hoàn tất (chờ xác nhận / đã xác nhận / đang giao), không thể ngừng hoạt động");
            }
        }
        branch.setStatus(target);
        Branch saved = branchRepository.saveAndFlush(branch);
        log.info("Admin đổi trạng thái chi nhánh: id={}, status={}", saved.getId(), saved.getStatus());
        return toResponse(saved);
    }

    private Branch lockBranch(Long id) {
        return branchRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new CatalogResourceNotFoundException("Không tìm thấy chi nhánh: " + id));
    }

    private static void apply(Branch branch, AdminBranchRequest request) {
        branch.setName(request.name().trim());
        branch.setPhone(blankToNull(request.phone()));
        branch.setAddress(request.address().trim());
    }

    private AdminBranchResponse toResponse(Branch b) {
        String managerName = b.getManagerId() == null ? null
                : userRepository.findById(b.getManagerId()).map(User::getFullName).orElse(null);
        return toResponse(b, managerName);
    }

    private static AdminBranchResponse toResponse(Branch b, String managerName) {
        return new AdminBranchResponse(
                b.getId(),
                b.getName(),
                b.getPhone(),
                b.getAddress(),
                b.getStatus().name(),
                b.getCreatedAt(),
                b.getUpdatedAt(),
                b.getManagerId(),
                managerName
        );
    }

    private static ActiveStatus parseStatus(String status) {
        try {
            return ActiveStatus.valueOf(status.trim());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("Trạng thái chỉ nhận ACTIVE hoặc INACTIVE");
        }
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
