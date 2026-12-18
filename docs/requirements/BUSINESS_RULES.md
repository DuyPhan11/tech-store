# Quy tắc nghiệp vụ — được tổng hợp từ báo cáo và các phần sửa 1–9

> Quy ước triển khai được nhóm dự kiến. Các điểm trái với nội dung GVHD phê duyệt phải được xử lý qua `docs/team/DECISIONS.md`.

## 1. Xác thực và phân quyền
- OTP đăng ký email: 6 số, 5 phút, chờ 60 giây mới gửi lại; xác minh thành công rồi tạo `users`, `ROLE_CUSTOMER`, `carts`; OTP lưu hash, dùng 1 lần.
- Reset password: OTP 6 số, 15 phút, tối đa 5 lần sai; không tiết lộ email tồn tại; hash mật khẩu BCrypt.
- `ROLE_ADMIN` có quyền quản trị của `ROLE_STAFF`; quyền Customer là role riêng. `LOCKED` không sử dụng được API bảo vệ.

## 2. Giỏ hàng, mua ngay và giá
- Một cart/user, một dòng/product. Thêm/sửa giỏ không giữ hay trừ tồn.
- `CART`: checkout chỉ dùng `selectedCartItemIds` thuộc người đăng nhập; xóa những dòng đã đặt sau khi thành công.
- `BUY_NOW`: lấy `productId` và `quantity`, không thay đổi giỏ.
- Giá/tổng tiền từ database tại checkout, không tin số tiền gửi từ frontend.

## 3. Đơn hàng và thanh toán
- Đơn hàng mới `PENDING`; sau đó `CONFIRMED → SHIPPING → COMPLETED`.
- Chỉ `PENDING`/`CONFIRMED` hủy được (`CANCELLED`).
- COD: Payment `UNPAID`, hoàn tất COD mới chuyển `PAID`; hủy COD chưa thu: `CANCELLED`.
- ONLINE_MOCK thành công: `PAID` + tạo đơn; giả lập thất bại: KHÔNG tạo Order/Payment/CouponUsage, không trừ kho, không sửa giỏ.
- VNPAY Sandbox (ADR-031): bước tạo URL chỉ kiểm tra hợp lệ và ký `HMAC-SHA512`, chưa trừ kho/tạo đơn; chỉ khi VNPay trả về `vnp_ResponseCode = "00"` và chữ ký hợp lệ mới khóa/trừ tồn kho, tạo Order/Payment (`PAID`) và xóa giỏ hàng đã đặt. Thất bại hoặc hủy: KHÔNG tạo đơn, không trừ kho, không sửa giỏ.
- MOMO Sandbox (ADR-032): bước tạo giao dịch gọi MoMo Sandbox (`/v2/gateway/api/create`, ký `HMAC-SHA256`), chưa trừ kho/tạo đơn; chỉ khi MoMo trả về `resultCode = "0"` và chữ ký hợp lệ mới khóa/trừ tồn kho, tạo Order/Payment (`PAID`) và xóa giỏ hàng đã đặt. Thất bại hoặc hủy: KHÔNG tạo đơn, không trừ kho, không sửa giỏ.
- Hủy online đã trả (`ONLINE_MOCK` / `VNPAY` / `MOMO`): giả lập hoàn tiền rồi `REFUNDED`; trạng thái `orders.payment_status` và `payments.status` khớp.
- Chống tạo đơn trùng khi retry (idempotency design được chốt trước khi code checkout).

## 4. Coupon
- `PERCENTAGE`/`FIXED_AMOUNT`, tối đa một coupon/đơn.
- Preview không tiêu lượt. Khi checkout kiểm tra coupon còn hiệu lực, lượt dùng, đã dùng, min order, trong transaction có khóa.
- `used_count` = số usage `ACTIVE`. Một user tối đa một usage `ACTIVE`/coupon.
- Hủy hợp lệ đổi `ACTIVE → REVERSED`, hoàn used_count đúng một lần. Không xóa lịch sử.

## 5. Tồn kho và chi nhánh
- Một inventory/product/branch; số lượng >=0.
- Trừ kho sau checkout thành công; hủy hợp lệ hoàn kho đúng một lần về chi nhánh gốc.
- `INBOUND`, `OUTBOUND`, `SET` và `TRANSFER` phải lock/transaction nhất quán; chuyển kho không làm đổi tổng tồn.
- `INACTIVE` branch không nhận đơn/chuyển kho; không vô hiệu hóa branch có PENDING/CONFIRMED/SHIPPING.

## 6. Cloudinary
- React chọn file; Spring Boot kiểm tra quyền/định dạng/dung lượng trước khi upload authenticated qua Cloudinary.
- MySQL lưu `secure_url` + `public_id`; không đưa secret lên frontend.
- Nếu DB fail sau upload, dọn dẹp bù trừ. Không xóa ảnh khi snapshot order_items còn tham chiếu.

## 7. Đánh giá
- Customer chỉ tạo review cho product trong order `COMPLETED` của mình; một bộ (user, product, order) chỉ một review cả khi đã ẩn.
- Review `VISIBLE`, `HIDDEN_BY_OWNER`, `HIDDEN_BY_ADMIN`. Điểm trung bình tính từ VISIBLE.
- Admin ẩn vi phạm và ghi audit, không xóa vật lý.

## 8. Tiêu chí kiểm thử bất biến
- Hai khách cùng mua hàng cuối: chỉ số lượng giao dịch thành công phù hợp tồn thực, không tồn âm.
- Gửi hủy đơn hai lần: kho/coupon chỉ được hoàn một lần.
- Guest/Customer không gọi được admin APIs; không sửa được tài nguyên người khác.

## 8. Sản phẩm yêu thích (UC21)
- Yêu cầu đăng nhập quyền `ROLE_CUSTOMER` (tài khoản `ACTIVE`); khách vãng lai bấm yêu thích sẽ được điều hướng sang trang đăng nhập.
- Mỗi người dùng tối đa 1 bản ghi yêu thích cho mỗi sản phẩm (`UNIQUE(user_id, product_id)`). Thêm lại sản phẩm đã yêu thích mang tính idempotent.
- Chỉ cho phép thêm sản phẩm đang `ACTIVE`; sản phẩm không tồn tại hoặc `INACTIVE` trả `404 Not Found`.
- Xóa khỏi yêu thích chỉ xóa bản ghi thuộc chính người dùng đang đăng nhập.

## 9. Chatbox tư vấn cửa hàng & gợi ý sản phẩm (UC22)
- Hoạt động công khai (`Guest` và `Customer`) ở giao diện mua sắm; lịch sử hội thoại lưu tạm trong `sessionStorage` của trình duyệt, không lưu vào MySQL.
- Chỉ trả lời các câu hỏi liên quan đến Tech Store (sản phẩm, giá bán, tồn kho, chi nhánh, khuyến mãi, giờ mở cửa, giao hàng, thanh toán COD/VNPay/MoMo, hủy đơn); từ chối lịch sự mọi chủ đề ngoài lề.
- Backend áp dụng RAG truy xuất tối đa 8 sản phẩm `ACTIVE` phù hợp nhất từ MySQL để làm ngữ cảnh (không gửi toàn bộ database lên LLM), giới hạn độ dài câu hỏi `<= 400` ký tự, giữ tối đa 6 tin nhắn gần nhất, giới hạn `maxOutputTokens` và rate limit theo IP.
- Khi chưa cấu hình `GEMINI_API_KEY` hoặc gọi LLM thất bại, backend trả lời fallback theo dữ liệu thật trong DB để không gián đoạn trải nghiệm.
