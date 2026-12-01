package com.techstore.user;

import com.techstore.product.repository.BranchRepository;
import com.techstore.user.entity.Role;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.RoleRepository;
import com.techstore.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Dữ liệu test UC15 (ADR-028): tài khoản mới với 1 role cho trước. */
@Component
public class UserTestSupport {

    public static final String PASSWORD = "Test@12345";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final BranchRepository branchRepository;

    public UserTestSupport(UserRepository userRepository, RoleRepository roleRepository, PasswordEncoder passwordEncoder,
                           BranchRepository branchRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.branchRepository = branchRepository;
    }

    /** roleName dạng "ROLE_STAFF"; tên chứa {@code tag} để lọc theo q. */
    public User newUser(String roleName, String tag) {
        Role role = roleRepository.findByName(roleName).orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail("u15-" + suffix + "@techstore.vn");
        u.setPhone("08" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000)));
        u.setFullName(tag + " " + suffix);
        u.setPassword(passwordEncoder.encode(PASSWORD));
        u.setStatus(UserStatus.ACTIVE);
        u.setRoles(new HashSet<>(Set.of(role)));
        // UC16 (ADR-029, operator chọn): STAFF/ADMIN luôn thuộc một chi nhánh — gán chi nhánh demo ACTIVE
        if (!"ROLE_CUSTOMER".equals(roleName)) {
            u.setBranchId(branchRepository.findFirstByNameOrderByIdAsc("Chi nhánh Quận 1").orElseThrow().getId());
        }
        return userRepository.saveAndFlush(u);
    }

    /** Khóa trực tiếp mọi ADMIN ACTIVE khác (dựng kịch bản "ADMIN ACTIVE cuối cùng"). */
    public void lockOtherActiveAdmins(Set<Long> keepIds) {
        for (User u : userRepository.findAll()) {
            boolean admin = u.getRoles().stream().anyMatch(r -> "ROLE_ADMIN".equals(r.getName()));
            if (admin && u.getStatus() == UserStatus.ACTIVE && !keepIds.contains(u.getId())) {
                u.setStatus(UserStatus.LOCKED);
                userRepository.saveAndFlush(u);
            }
        }
    }
}
