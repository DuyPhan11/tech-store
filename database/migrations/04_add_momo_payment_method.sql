-- Migration 04: Bổ sung phương thức thanh toán MOMO (ADR-032)
-- Nếu DB tạo bằng Hibernate ddl-auto (kiểu ENUM):
ALTER TABLE orders
  MODIFY COLUMN payment_method ENUM('COD', 'ONLINE_MOCK', 'VNPAY', 'MOMO') NOT NULL;

ALTER TABLE payments
  MODIFY COLUMN payment_method ENUM('COD', 'ONLINE_MOCK', 'VNPAY', 'MOMO') NOT NULL;

-- Nếu DB tạo từ script chuẩn 01_schema_21_tables_mysql8.sql (có CHECK constraint ck_orders_method / ck_payments_method),
-- chạy thêm 2 lệnh sau nếu các constraint đó tồn tại:
-- ALTER TABLE orders DROP CHECK ck_orders_method, ADD CONSTRAINT ck_orders_method CHECK (payment_method IN ('COD', 'ONLINE_MOCK', 'VNPAY', 'MOMO'));
-- ALTER TABLE payments DROP CHECK ck_payments_method, ADD CONSTRAINT ck_payments_method CHECK (payment_method IN ('COD', 'ONLINE_MOCK', 'VNPAY', 'MOMO'));
