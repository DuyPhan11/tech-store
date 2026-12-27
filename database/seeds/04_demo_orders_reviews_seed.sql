-- =========================================================================
-- Tech Store - Seed Data: Demo Customers, Orders, Payments & Reviews
-- Đáp ứng đầy đủ ràng buộc nghiệp vụ trong 02_kiem_tra_schema_sau_khi_tao.sql
-- Có thể chạy lại an toàn (idempotent theo email / order_code / review key).
-- =========================================================================

SET NAMES utf8mb4;

-- 1. Tài khoản khách hàng mẫu (dùng chung password hash với customer@techstore.vn)
SET @demo_pw := (SELECT password FROM users WHERE email = 'customer@techstore.vn' LIMIT 1);

INSERT IGNORE INTO users (email, phone, password, full_name, status, created_at, updated_at) VALUES
('tuan.nguyen@techstore.vn', '0918111222', @demo_pw, 'Nguyễn Minh Tuấn', 'ACTIVE', '2026-12-01 09:15:00', NOW()),
('vy.le@techstore.vn', '0918222333', @demo_pw, 'Lê Thảo Vy', 'ACTIVE', '2026-12-03 14:20:00', NOW()),
('nam.tran@techstore.vn', '0918333444', @demo_pw, 'Trần Hoàng Nam', 'ACTIVE', '2026-12-05 10:05:00', NOW()),
('huy.pham@techstore.vn', '0918444555', @demo_pw, 'Phạm Gia Huy', 'ACTIVE', '2026-12-08 16:40:00', NOW());

INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.name = 'ROLE_CUSTOMER'
WHERE u.email IN (
  'tuan.nguyen@techstore.vn',
  'vy.le@techstore.vn',
  'nam.tran@techstore.vn',
  'huy.pham@techstore.vn'
);

-- Lưu id chi nhánh chuẩn (nhỏ nhất theo tên)
SET @branch_q1 := (SELECT id FROM branches WHERE name = 'Chi nhánh Quận 1' ORDER BY id ASC LIMIT 1);
SET @branch_q7 := (SELECT id FROM branches WHERE name = 'Chi nhánh Quận 7' ORDER BY id ASC LIMIT 1);

-- 2. Tạo 14 đơn hàng mẫu trải đều trong 2 tuần gần đây (chia đều Quận 1 & Quận 7, đủ trạng thái)
INSERT IGNORE INTO orders (
  order_code, user_id, branch_id, recipient_name, recipient_phone, shipping_address,
  total_items_amount, discount_amount, final_amount, status, payment_method, payment_status,
  notes, created_at, updated_at
) VALUES
('ORD-202612-DEMO01', (SELECT id FROM users WHERE email='tuan.nguyen@techstore.vn'), @branch_q1,
 'Nguyễn Minh Tuấn', '0918111222', '45 Hai Bà Trưng, Phường Bến Nghé, Quận 1, TP. HCM',
 0, 0, 0, 'COMPLETED', 'VNPAY', 'PAID', 'Giao giờ hành chính giúp mình', '2026-12-15 10:20:00', '2026-12-16 15:10:00'),

('ORD-202612-DEMO02', (SELECT id FROM users WHERE email='vy.le@techstore.vn'), @branch_q7,
 'Lê Thảo Vy', '0918222333', '118 Nguyễn Đức Cảnh, Phường Tân Phong, Quận 7, TP. HCM',
 0, 0, 0, 'COMPLETED', 'MOMO', 'PAID', NULL, '2026-12-17 14:35:00', '2026-12-18 11:00:00'),

('ORD-202612-DEMO03', (SELECT id FROM users WHERE email='nam.tran@techstore.vn'), @branch_q1,
 'Trần Hoàng Nam', '0918333444', '210 Cách Mạng Tháng Tám, Phường 10, Quận 3, TP. HCM',
 0, 0, 0, 'COMPLETED', 'COD', 'PAID', 'Gọi trước khi giao 15 phút', '2026-12-19 09:45:00', '2026-12-20 16:30:00'),

('ORD-202612-DEMO04', (SELECT id FROM users WHERE email='huy.pham@techstore.vn'), @branch_q7,
 'Phạm Gia Huy', '0918444555', '72 Lâm Văn Bền, Phường Tân Kiểng, Quận 7, TP. HCM',
 0, 0, 0, 'COMPLETED', 'VNPAY', 'PAID', NULL, '2026-12-21 11:10:00', '2026-12-22 09:50:00'),

('ORD-202612-DEMO05', (SELECT id FROM users WHERE email='tuan.nguyen@techstore.vn'), @branch_q7,
 'Nguyễn Minh Tuấn', '0918111222', '45 Hai Bà Trưng, Phường Bến Nghé, Quận 1, TP. HCM',
 0, 0, 0, 'COMPLETED', 'MOMO', 'PAID', 'Kiểm tra kỹ seal trước khi gửi', '2026-12-22 15:25:00', '2026-12-23 14:15:00'),

('ORD-202612-DEMO06', (SELECT id FROM users WHERE email='vy.le@techstore.vn'), @branch_q1,
 'Lê Thảo Vy', '0918222333', '118 Nguyễn Đức Cảnh, Phường Tân Phong, Quận 7, TP. HCM',
 0, 0, 0, 'COMPLETED', 'VNPAY', 'PAID', NULL, '2026-12-23 10:05:00', '2026-12-24 10:20:00'),

('ORD-202612-DEMO07', (SELECT id FROM users WHERE email='nam.tran@techstore.vn'), @branch_q7,
 'Trần Hoàng Nam', '0918333444', '210 Cách Mạng Tháng Tám, Phường 10, Quận 3, TP. HCM',
 0, 0, 0, 'COMPLETED', 'COD', 'PAID', NULL, '2026-12-24 16:40:00', '2026-12-25 17:00:00'),

('ORD-202612-DEMO08', (SELECT id FROM users WHERE email='huy.pham@techstore.vn'), @branch_q1,
 'Phạm Gia Huy', '0918444555', '72 Lâm Văn Bền, Phường Tân Kiểng, Quận 7, TP. HCM',
 0, 0, 0, 'COMPLETED', 'VNPAY', 'PAID', 'Xuất hóa đơn điện tử theo email', '2026-12-25 09:30:00', '2026-12-26 11:45:00'),

('ORD-202612-DEMO09', (SELECT id FROM users WHERE email='tuan.nguyen@techstore.vn'), @branch_q1,
 'Nguyễn Minh Tuấn', '0918111222', '45 Hai Bà Trưng, Phường Bến Nghé, Quận 1, TP. HCM',
 0, 0, 0, 'COMPLETED', 'COD', 'PAID', NULL, '2026-12-26 10:15:00', '2026-12-26 18:05:00'),

('ORD-202612-DEMO10', (SELECT id FROM users WHERE email='vy.le@techstore.vn'), @branch_q7,
 'Lê Thảo Vy', '0918222333', '118 Nguyễn Đức Cảnh, Phường Tân Phong, Quận 7, TP. HCM',
 0, 0, 0, 'COMPLETED', 'MOMO', 'PAID', 'Đóng gói chống sốc cẩn thận', '2026-12-26 14:50:00', '2026-12-27 07:30:00'),

('ORD-202612-DEMO11', (SELECT id FROM users WHERE email='nam.tran@techstore.vn'), @branch_q1,
 'Trần Hoàng Nam', '0918333444', '210 Cách Mạng Tháng Tám, Phường 10, Quận 3, TP. HCM',
 0, 0, 0, 'SHIPPING', 'VNPAY', 'PAID', NULL, '2026-12-26 19:20:00', '2026-12-27 07:40:00'),

('ORD-202612-DEMO12', (SELECT id FROM users WHERE email='huy.pham@techstore.vn'), @branch_q7,
 'Phạm Gia Huy', '0918444555', '72 Lâm Văn Bền, Phường Tân Kiểng, Quận 7, TP. HCM',
 0, 0, 0, 'SHIPPING', 'COD', 'UNPAID', 'Giao trong ngày giúp mình', '2026-12-27 06:50:00', '2026-12-27 07:45:00'),

('ORD-202612-DEMO13', (SELECT id FROM users WHERE email='tuan.nguyen@techstore.vn'), @branch_q1,
 'Nguyễn Minh Tuấn', '0918111222', '45 Hai Bà Trưng, Phường Bến Nghé, Quận 1, TP. HCM',
 0, 0, 0, 'CONFIRMED', 'MOMO', 'PAID', NULL, '2026-12-27 07:15:00', '2026-12-27 07:50:00'),

('ORD-202612-DEMO14', (SELECT id FROM users WHERE email='vy.le@techstore.vn'), @branch_q7,
 'Lê Thảo Vy', '0918222333', '118 Nguyễn Đức Cảnh, Phường Tân Phong, Quận 7, TP. HCM',
 0, 0, 0, 'PENDING', 'COD', 'UNPAID', 'Liên hệ trước khi giao', '2026-12-27 07:55:00', '2026-12-27 07:55:00');

-- 3. Chi tiết sản phẩm từng đơn (chỉ thêm nếu đơn chưa có order_items)
INSERT INTO order_items (order_id, product_id, product_name, product_sku, product_image, unit_price, quantity, subtotal_amount)
SELECT o.id, p.id, p.name, p.sku,
       (SELECT pi.image_url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.is_primary DESC, pi.display_order ASC LIMIT 1),
       p.price, spec.qty, p.price * spec.qty
FROM (
  SELECT 'ORD-202612-DEMO01' AS ocode, '260301642' AS sku, 1 AS qty
  UNION ALL SELECT 'ORD-202612-DEMO01', '230901164', 1
  UNION ALL SELECT 'ORD-202612-DEMO02', '230900669', 1
  UNION ALL SELECT 'ORD-202612-DEMO02', '251017429', 1
  UNION ALL SELECT 'ORD-202612-DEMO03', '261001309', 1
  UNION ALL SELECT 'ORD-202612-DEMO03', '241002398', 1
  UNION ALL SELECT 'ORD-202612-DEMO04', '260701770', 1
  UNION ALL SELECT 'ORD-202612-DEMO04', '250911673', 1
  UNION ALL SELECT 'ORD-202612-DEMO05', '250300672', 1
  UNION ALL SELECT 'ORD-202612-DEMO05', '250808772', 1
  UNION ALL SELECT 'ORD-202612-DEMO06', '260302512', 1
  UNION ALL SELECT 'ORD-202612-DEMO06', '240201246', 1
  UNION ALL SELECT 'ORD-202612-DEMO07', '260305632', 1
  UNION ALL SELECT 'ORD-202612-DEMO07', '250806453', 1
  UNION ALL SELECT 'ORD-202612-DEMO07', '250808784', 1
  UNION ALL SELECT 'ORD-202612-DEMO08', '260407198', 1
  UNION ALL SELECT 'ORD-202612-DEMO08', '260602321', 1
  UNION ALL SELECT 'ORD-202612-DEMO09', '260902421', 1
  UNION ALL SELECT 'ORD-202612-DEMO09', '250808757', 1
  UNION ALL SELECT 'ORD-202612-DEMO09', '250900128', 1
  UNION ALL SELECT 'ORD-202612-DEMO10', '230900668', 1
  UNION ALL SELECT 'ORD-202612-DEMO10', '260303867', 1
  UNION ALL SELECT 'ORD-202612-DEMO10', '250911697', 1
  UNION ALL SELECT 'ORD-202612-DEMO11', '260303605', 1
  UNION ALL SELECT 'ORD-202612-DEMO12', '260805394', 1
  UNION ALL SELECT 'ORD-202612-DEMO12', '230901164', 2
  UNION ALL SELECT 'ORD-202612-DEMO13', '240900701', 1
  UNION ALL SELECT 'ORD-202612-DEMO14', '260302495', 1
) spec
JOIN orders o ON o.order_code = spec.ocode
JOIN products p ON p.sku = spec.sku
WHERE NOT EXISTS (SELECT 1 FROM order_items oi WHERE oi.order_id = o.id);

-- Đồng bộ tổng tiền orders theo đúng tổng order_items (đảm bảo ck_orders_money luôn hợp lệ)
UPDATE orders o
JOIN (
  SELECT order_id, SUM(subtotal_amount) AS items_sum
  FROM order_items
  GROUP BY order_id
) s ON s.order_id = o.id
SET o.total_items_amount = s.items_sum,
    o.final_amount = s.items_sum - o.discount_amount
WHERE o.order_code LIKE 'ORD-202612-DEMO%';

-- 4. Bản ghi thanh toán khớp 1-1 với mỗi đơn (đảm bảo rule 11)
INSERT IGNORE INTO payments (order_id, payment_method, transaction_code, amount, status, paid_at, created_at)
SELECT o.id, o.payment_method,
       CASE
         WHEN o.payment_method IN ('VNPAY', 'MOMO') THEN CONCAT(o.payment_method, '-', o.order_code)
         ELSE NULL
       END,
       o.final_amount,
       o.payment_status,
       CASE WHEN o.payment_status = 'PAID' THEN o.updated_at ELSE NULL END,
       o.created_at
FROM orders o
WHERE o.order_code LIKE 'ORD-202612-DEMO%';

-- 5. Làm sạch nội dung 2 review thử nghiệm cũ (không thay đổi trạng thái kiểm duyệt)
UPDATE reviews r
JOIN products p ON p.id = r.product_id
SET r.comment = 'iPhone 16 màu hồng cực xinh, máy chính hãng nguyên seal, camera nét và pin dùng rất ổn.'
WHERE r.status = 'VISIBLE' AND p.sku = '240900701' AND TRIM(r.comment) = 'test';

UPDATE reviews r
SET r.comment = 'Bình luận spam quảng cáo vi phạm quy chuẩn'
WHERE r.status = 'HIDDEN_BY_ADMIN' AND r.comment LIKE '%?%';

-- 6. Sinh 27 đánh giá tiếng Việt thực tế gắn với đúng đơn COMPLETED (VISIBLE)
INSERT IGNORE INTO reviews (user_id, product_id, order_id, rating, comment, status, created_at, updated_at)
SELECT o.user_id, p.id, o.id, spec.rating, spec.comment, 'VISIBLE',
       DATE_ADD(o.updated_at, INTERVAL 2 HOUR), DATE_ADD(o.updated_at, INTERVAL 2 HOUR)
FROM (
  SELECT 'ORD-202612-DEMO01' AS ocode, '260301642' AS sku, 5 AS rating,
         'Máy mỏng nhẹ đúng như mô tả, 16GB RAM mở nhiều tab Chrome và làm việc văn phòng rất mượt. Giao nhanh trong ngày.' AS comment
  UNION ALL SELECT 'ORD-202612-DEMO01', '230901164', 5,
         'Chuột cầm vừa tay, nút bấm êm và nhạy, mức giá rất hợp lý trong tầm phân khúc.'
  UNION ALL SELECT 'ORD-202612-DEMO02', '230900669', 5,
         'Màu hồng nhìn ngoài thực tế rất sang, máy nguyên seal chính hãng VN/A, đóng gói cẩn thận.'
  UNION ALL SELECT 'ORD-202612-DEMO02', '251017429', 4,
         'Tai nghe nhẹ đeo lâu không đau tai, kết nối không dây ổn định. Micro lọc ồn ổn trong tầm giá.'
  UNION ALL SELECT 'ORD-202612-DEMO03', '261001309', 5,
         'Chiến mượt các game FPS và đồ họa cơ bản, tản nhiệt tốt hơn mong đợi. Nhân viên giao hàng hỗ trợ nhiệt tình.'
  UNION ALL SELECT 'ORD-202612-DEMO03', '241002398', 5,
         'Bàn phím Red Switch gõ êm, LED đẹp và hoàn thiện chắc chắn, rất hài lòng.'
  UNION ALL SELECT 'ORD-202612-DEMO04', '260701770', 5,
         'Tần số quét cao chơi game cực kỳ mượt, tấm nền IPS màu sắc chuẩn và chân đế linh hoạt.'
  UNION ALL SELECT 'ORD-202612-DEMO04', '250911673', 5,
         'Trọng lượng siêu nhẹ, rê chuột chính xác, pin dùng cả tuần mới cần sạc lại.'
  UNION ALL SELECT 'ORD-202612-DEMO05', '250300672', 5,
         'iPad Gen 11 màn hình sáng đẹp, chip A16 xử lý nhanh, phù hợp cho cả học tập và giải trí.'
  UNION ALL SELECT 'ORD-202612-DEMO05', '250808772', 4,
         'Loa nhỏ gọn dễ mang theo, âm thanh trong trẻo, pin bền. Hợp nghe nhạc nhẹ trong phòng.'
  UNION ALL SELECT 'ORD-202612-DEMO06', '260302512', 5,
         'Thiết kế nhôm sang trọng, chip Ultra 5 chạy mát và pin trụ được hơn 8 tiếng làm việc liên tục.'
  UNION ALL SELECT 'ORD-202612-DEMO06', '240201246', 5,
         'Layout nhỏ gọn cực kỳ tiện mang đi làm, gõ đầm tay và chuyển đổi kết nối không dây nhanh.'
  UNION ALL SELECT 'ORD-202612-DEMO07', '260305632', 4,
         'Màu xám than lịch sự, màn hình 120Hz vuốt mượt, pin 5000mAh dùng thoải mái cả ngày.'
  UNION ALL SELECT 'ORD-202612-DEMO07', '250806453', 4,
         'Giá mềm mà đeo khá êm, kết nối Bluetooth nhanh, pin trâu đúng như quảng cáo.'
  UNION ALL SELECT 'ORD-202612-DEMO07', '250808784', 5,
         'Âm bass chắc và dày hơn hẳn dòng cũ, mang đi dã ngoại nghe rất đã.'
  UNION ALL SELECT 'ORD-202612-DEMO08', '260407198', 5,
         'Ryzen 7 + RTX 3050 chạy render và chơi game rất ổn định, showroom Quận 1 tư vấn rõ ràng.'
  UNION ALL SELECT 'ORD-202612-DEMO08', '260602321', 4,
         'Màn hình 200Hz mượt mà, viền mỏng đẹp, màu hơi thiên lạnh chút nhưng chỉnh lại là chuẩn.'
  UNION ALL SELECT 'ORD-202612-DEMO09', '260902421', 4,
         'Có sẵn Windows và Office bản quyền nên mua về dùng học tập ngay rất tiện.'
  UNION ALL SELECT 'ORD-202612-DEMO09', '250808757', 5,
         'Màn hình LG hiển thị chữ sắc nét, không bị mỏi mắt khi code lâu.'
  UNION ALL SELECT 'ORD-202612-DEMO09', '250900128', 3,
         'Máy tính bảng giá tốt cho bé học online, loa to rõ nhưng tốc độ phản hồi ở mức khá.'
  UNION ALL SELECT 'ORD-202612-DEMO10', '230900668', 5,
         'iPhone 15 đen nhám cầm chắc tay, cổng Type-C rất tiện, giao hàng từ chi nhánh Quận 7 cực nhanh.'
  UNION ALL SELECT 'ORD-202612-DEMO10', '260303867', 5,
         'Dòng ProBook bàn phím gõ rất sướng, bảo mật tốt, chạy đa nhiệm cực mượt.'
  UNION ALL SELECT 'ORD-202612-DEMO10', '250911697', 5,
         'Độ phân giải 4K nét căng, làm đồ họa và xem phim đều tuyệt vời trong tầm giá 5 triệu.'
) spec
JOIN orders o ON o.order_code = spec.ocode
JOIN products p ON p.sku = spec.sku;
