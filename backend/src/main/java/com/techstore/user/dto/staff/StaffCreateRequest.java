package com.techstore.user.dto.staff;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /api/admin/staff (UC16, ADR-029). Email trim + lowercase ở service; mật khẩu chỉ dùng để băm BCrypt. */
public record StaffCreateRequest(
        @NotBlank(message = "Họ và tên không được để trống")
        @Size(max = 100, message = "Họ và tên tối đa 100 ký tự")
        String fullName,

        @NotBlank(message = "Địa chỉ email không được để trống")
        @Email(message = "Địa chỉ email không đúng định dạng")
        @Size(max = 100, message = "Email tối đa 100 ký tự")
        String email,

        @NotBlank(message = "Số điện thoại không được để trống")
        @Pattern(regexp = "^(0|\\+84)[0-9]{9,10}$", message = "Số điện thoại không đúng định dạng")
        String phone,

        @NotBlank(message = "Mật khẩu không được để trống")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,100}$",
                message = "Mật khẩu 8–100 ký tự, gồm cả chữ và số")
        String password,

        @NotBlank(message = "Vui lòng chọn vai trò")
        @Pattern(regexp = "STAFF|ADMIN", message = "Vai trò phải là STAFF hoặc ADMIN")
        String role,

        Long branchId
) {
    /** Chuẩn hóa trước khi Bean Validation chạy: email trim + lowercase (ADR-029 mục 3). */
    public StaffCreateRequest {
        if (email != null) {
            email = email.trim().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Không in mật khẩu ra log nếu record bị toString(). */
    @Override
    public String toString() {
        return "StaffCreateRequest[fullName=" + fullName + ", email=" + email + ", phone=" + phone
                + ", role=" + role + ", branchId=" + branchId + "]";
    }
}
