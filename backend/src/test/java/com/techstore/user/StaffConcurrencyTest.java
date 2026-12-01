package com.techstore.user;

import com.techstore.common.exception.DuplicateResourceException;
import com.techstore.product.repository.BranchRepository;
import com.techstore.user.dto.staff.StaffCreateRequest;
import com.techstore.user.repository.UserRepository;
import com.techstore.user.service.AdminStaffService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UC16 (ADR-029) — tạo trùng email/SĐT đồng thời: đúng 1 thành công, bên kia 409 (DuplicateResourceException),
 * không trả lỗi 500. H2 riêng, KHÔNG @Transactional (commit thật, ràng buộc UNIQUE tranh chấp).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:uc16conc;DB_CLOSE_DELAY=-1;MODE=MySQL;NON_KEYWORDS=USER;LOCK_TIMEOUT=20000")
class StaffConcurrencyTest {

    @Autowired private AdminStaffService adminStaffService;
    @Autowired private UserRepository userRepository;
    @Autowired private BranchRepository branchRepository;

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

    private Long branchId() {
        return branchRepository.findFirstByNameOrderByIdAsc("Chi nhánh Quận 1").orElseThrow().getId();
    }

    private static String phone() {
        return "06" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
    }

    private static void assertOneCreated(List<Object> results) {
        assertEquals(1, results.stream().filter(r -> !(r instanceof Exception)).count(), "Kết quả: " + results);
        assertEquals(1, results.stream().filter(r -> r instanceof DuplicateResourceException).count(), "Kết quả: " + results);
    }

    @Test
    @DisplayName("2 request tạo cùng email (khác SĐT) đồng thời: 1 thành công, 1 bị 409")
    void sameEmailConcurrently() throws Exception {
        Long actor = userRepository.findByEmail("admin@techstore.vn").orElseThrow().getId();
        String email = "dup-" + UUID.randomUUID().toString().substring(0, 8) + "@techstore.vn";
        Long branch = branchId();
        List<Object> results = runConcurrently(
                () -> adminStaffService.create(actor, new StaffCreateRequest("A", email, phone(), "Matkhau123", "STAFF", branch)),
                () -> adminStaffService.create(actor, new StaffCreateRequest("B", email, phone(), "Matkhau123", "STAFF", branch)));
        assertOneCreated(results);
        assertTrue(userRepository.findByEmail(email).isPresent());
    }

    @Test
    @DisplayName("2 request tạo cùng SĐT (khác email) đồng thời: 1 thành công, 1 bị 409")
    void samePhoneConcurrently() throws Exception {
        Long actor = userRepository.findByEmail("admin@techstore.vn").orElseThrow().getId();
        String phone = phone();
        Long branch = branchId();
        String s = UUID.randomUUID().toString().substring(0, 8);
        List<Object> results = runConcurrently(
                () -> adminStaffService.create(actor, new StaffCreateRequest("A", "p1-" + s + "@techstore.vn", phone, "Matkhau123", "STAFF", branch)),
                () -> adminStaffService.create(actor, new StaffCreateRequest("B", "p2-" + s + "@techstore.vn", phone, "Matkhau123", "STAFF", branch)));
        assertOneCreated(results);
        assertTrue(userRepository.findByPhone(phone).isPresent());
    }
}
