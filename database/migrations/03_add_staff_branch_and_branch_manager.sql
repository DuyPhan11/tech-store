-- Migration: Gắn nhân viên với chi nhánh và người quản lý chi nhánh (UC16, ADR-029)
-- Database: MySQL 8
-- Chỉ ADD COLUMN NULL + index + FK; KHÔNG đổi/xóa dữ liệu hiện có. Vẫn 21 bảng.
-- Chạy TRƯỚC khi khởi động backend (ddl-auto: update có thể tự thêm cột không kèm FK → migration báo "Duplicate column").

ALTER TABLE users
  ADD COLUMN branch_id BIGINT NULL AFTER status,
  ADD KEY idx_users_branch_id (branch_id),
  ADD CONSTRAINT fk_users_branch FOREIGN KEY (branch_id) REFERENCES branches(id);

ALTER TABLE branches
  ADD COLUMN manager_id BIGINT NULL AFTER status,
  ADD KEY idx_branches_manager_id (manager_id),
  ADD CONSTRAINT fk_branches_manager FOREIGN KEY (manager_id) REFERENCES users(id);
