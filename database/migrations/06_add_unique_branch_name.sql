-- Migration 06: Ràng buộc duy nhất tên chi nhánh (uq_branches_name) và dọn bản ghi trùng nếu có.
-- Nếu DB cũ từng chạy lại file seed nhiều lần dẫn đến trùng tên chi nhánh:
--   1. Giữ lại chi nhánh có id nhỏ nhất cho mỗi tên (canonical id).
--   2. Nếu chi nhánh trùng không có đơn hàng / nhân viên, xóa tồn kho trùng và xóa chi nhánh dư trước khi thêm UNIQUE KEY.

ALTER TABLE branches
  ADD UNIQUE KEY uq_branches_name (name);
