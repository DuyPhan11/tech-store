package com.techstore.common.exception;

/**
 * Vi phạm quy tắc quản trị người dùng (UC15, ADR-028) → 409: tự khóa/tự đổi role, ADMIN ACTIVE cuối cùng,
 * đổi role tài khoản CUSTOMER hoặc tài khoản có nhiều role.
 */
public class UserManagementConflictException extends RuntimeException {
    public UserManagementConflictException(String message) {
        super(message);
    }
}
