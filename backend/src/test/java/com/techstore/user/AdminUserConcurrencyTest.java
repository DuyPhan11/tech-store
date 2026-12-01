package com.techstore.user;

import com.techstore.common.exception.UserManagementConflictException;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
import com.techstore.user.service.AdminUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ADR-028 — Đồng thời: 2 admin hạ quyền / khóa nhau cùng lúc vẫn còn ≥ 1 ADMIN ACTIVE.
 * H2 riêng, KHÔNG @Transactional: commit thật, khóa roles(ROLE_ADMIN) → user đích tranh chấp giữa các luồng.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:uc15conc;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER;LOCK_TIMEOUT=20000")
class AdminUserConcurrencyTest {

    @Autowired private AdminUserService adminUserService;
    @Autowired private UserRepository userRepository;
    @Autowired private UserTestSupport users;

    @SafeVarargs
    private List<Object> runConcurrently(Callable<Object>... tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        CountDownLatch ready = new CountDownLatch(tasks.length);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return task.call();
                    } catch (Exception ex) {
                        return ex;
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertOneWinner(List<Object> results) {
        long ok = results.stream().filter(r -> !(r instanceof Exception)).count();
        long conflicts = results.stream().filter(r -> r instanceof UserManagementConflictException).count();
        assertEquals(1, ok, "Kết quả: " + results);
        assertEquals(1, conflicts, "Kết quả: " + results);
    }

    @Test
    @DisplayName("2 admin (chỉ còn 2 ADMIN ACTIVE) hạ quyền nhau cùng lúc: đúng 1 thành công, còn 1 ADMIN ACTIVE")
    void twoAdminsDemoteEachOther() throws Exception {
        User a = users.newUser("ROLE_ADMIN", "ConcA");
        User b = users.newUser("ROLE_ADMIN", "ConcB");
        users.lockOtherActiveAdmins(Set.of(a.getId(), b.getId()));
        assertEquals(2, userRepository.countByRoleNameAndStatus("ROLE_ADMIN", UserStatus.ACTIVE));

        List<Object> results = runConcurrently(
                () -> adminUserService.updateRole(a.getId(), b.getId(), "STAFF"),
                () -> adminUserService.updateRole(b.getId(), a.getId(), "STAFF"));

        assertOneWinner(results);
        assertEquals(1, userRepository.countByRoleNameAndStatus("ROLE_ADMIN", UserStatus.ACTIVE));
    }

    @Test
    @DisplayName("2 admin (chỉ còn 2 ADMIN ACTIVE) khóa nhau cùng lúc: đúng 1 thành công, còn 1 ADMIN ACTIVE")
    void twoAdminsLockEachOther() throws Exception {
        User c = users.newUser("ROLE_ADMIN", "ConcC");
        User d = users.newUser("ROLE_ADMIN", "ConcD");
        users.lockOtherActiveAdmins(Set.of(c.getId(), d.getId()));
        assertEquals(2, userRepository.countByRoleNameAndStatus("ROLE_ADMIN", UserStatus.ACTIVE));

        List<Object> results = runConcurrently(
                () -> adminUserService.updateStatus(c.getId(), d.getId(), "LOCKED"),
                () -> adminUserService.updateStatus(d.getId(), c.getId(), "LOCKED"));

        assertOneWinner(results);
        assertEquals(1, userRepository.countByRoleNameAndStatus("ROLE_ADMIN", UserStatus.ACTIVE));
    }
}
