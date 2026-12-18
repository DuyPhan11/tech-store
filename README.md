# Tech Store — Hệ thống Thương mại Điện tử Công nghệ

Hệ thống web bán lẻ thiết bị công nghệ (**React 19 + TypeScript + Vite** ở Frontend, **Spring Boot 3.3.5 REST API** ở Backend, **MySQL 8** cho cơ sở dữ liệu quan hệ **22 bảng** và **Cloudinary** lưu trữ hình ảnh), bao phủ đầy đủ **22 Use Case (`UC01`–`UC22`)** cho bốn nhóm người dùng (**Guest, Customer, Staff, Admin**).

---

## Thành viên thực hiện

| STT | Họ và tên | Vai trò / Phụ trách |
| --- | --- | --- |
| 1 | **Phan Kế Duy** | Phân tích nghiệp vụ, Backend/Frontend luồng Khách hàng & Vận hành, kiểm thử |
| 2 | **Phạm Nguyễn Đăng Khoa** | Phân tích thiết kế, Backend/Frontend Quản trị Admin, Kho/Chi nhánh, Wishlist & Chatbox AI |

---

## Công nghệ sử dụng

- **Frontend:** React `19`, TypeScript `5.9`, Vite `7`, React Router `7`, ESLint `10`.
- **Backend:** Java `17`, Spring Boot `3.3.5` (Web, Security, Data JPA, Validation, Mail), JWT (`jjwt` `0.12.6`).
- **Cơ sở dữ liệu:** MySQL `8.0` (`mysql-connector-j`), H2 Database (phục vụ kiểm thử tự động độc lập).
- **Dịch vụ tích hợp:**
  - **Cloudinary (`cloudinary-http5` `2.4.0`):** tải lên & quản lý ảnh sản phẩm, ảnh đại diện người dùng, ảnh danh mục/thương hiệu từ Backend.
  - **Thanh toán Sandbox:** **VNPay Sandbox** (HMAC-SHA512), **MoMo Sandbox v2** (HMAC-SHA256), cùng `COD` và `ONLINE_MOCK`.
  - **Trợ lý AI (`Google Gemini API` – `gemini-2.5-flash`):** tư vấn cửa hàng & gợi ý sản phẩm dựa trên dữ liệu sản phẩm `ACTIVE` trong CSDL, kèm fallback không phụ thuộc khóa API.
  - **Email OTP (`SMTP TLS`):** gửi mã OTP đăng ký (`5 phút`) và khôi phục mật khẩu (`15 phút`).

---

## Tính năng chính (22 Use Case)

### Phía Khách hàng & Khách vãng lai (`UC01`–`UC10`, `UC21`–`UC22`)
- **Xác thực & Tài khoản (`UC01`–`UC03`, `UC10`):** Đăng ký / quên mật khẩu bằng OTP email (cooldown 60s, giới hạn 5 lần thử sai), đăng nhập email/SĐT + JWT `24h`, quản lý hồ sơ, đổi mật khẩu, tải lên ảnh đại diện Cloudinary, CRUD sổ địa chỉ và chọn địa chỉ mặc định.
- **Catalog & Mua sắm (`UC04`–`UC06`, `UC21`):** MegaMenu đồng bộ danh mục/thương hiệu CSDL, tìm kiếm tiếng Việt bỏ dấu, lọc theo danh mục cha-con / hãng / khoảng giá, sắp xếp toàn cục (`8 sản phẩm/trang`), xem chi tiết đa ảnh + tồn kho `MAX` theo chi nhánh `ACTIVE` + 4 sản phẩm tương tự, Mua ngay (`BUY_NOW` không làm thay đổi giỏ), Giỏ hàng và Danh sách sản phẩm yêu thích (`Wishlist`).
- **Thanh toán, Đơn hàng & Đánh giá (`UC07`–`UC09`):** Đặt hàng theo chi nhánh xử lý (kiểm tra tồn kho & coupon nguyên tử dưới khóa bi quan chống tranh chấp đồng thời), thanh toán **COD / VNPay Sandbox / MoMo Sandbox / Online Mock**, xem lịch sử (`5 đơn/trang`), hủy đơn `PENDING`/`CONFIRMED` (hoàn tồn kho & lượt dùng coupon tối đa 1 lần), đánh giá sao cho đơn `COMPLETED` và tự ẩn đánh giá.
- **Chatbox AI (`UC22`):** Cửa sổ chat nổi (`sessionStorage`), truy xuất Top 8 sản phẩm `ACTIVE` phù hợp ngữ cảnh và gợi ý tối đa 4 thẻ sản phẩm có liên kết mở chi tiết, lọc câu hỏi ngoài phạm vi cửa hàng và giới hạn tần suất `20 request/phút/IP`.

### Phía Quản trị & Nhân viên (`UC11`–`UC20`)
- **Vận hành (`Staff` & `Admin`):** Thống kê doanh thu đa chi nhánh (`7/30/90 ngày`, Top 5 bán chạy, cảnh báo tồn kho thấp `<= 10`), quản lý sản phẩm (SKU/slug duy nhất, giấu `costPrice` trên API công khai, tối đa 8 ảnh Cloudinary & 50 thông số), quản lý khuyến mãi (không xóa cứng, chỉ bật/tắt `active`), xử lý trạng thái đơn hàng (`PENDING → CONFIRMED → SHIPPING → COMPLETED` / hủy có lý do), điều chỉnh & chuyển kho nội bộ `TRANSFER` kèm khóa chi nhánh theo thứ tự tránh deadlock.
- **Quản trị cấp cao (`Admin`):** Quản lý danh mục cha-con & thương hiệu (`country`), quản lý chi nhánh & trưởng chi nhánh (chặn vô hiệu hóa khi còn đơn mở), quản lý nhân viên & người dùng (khóa/mở khóa, chuyển đổi `STAFF ↔ ADMIN`, bảo vệ Admin `ACTIVE` cuối cùng), kiểm duyệt ẩn đánh giá (`HIDDEN_BY_ADMIN`) kèm ghi nhật ký `audit_logs`.

---

## Cấu trúc thư mục

```text
tech-store/
├── backend/                  # Spring Boot REST API (Java 17, Maven Wrapper)
│   ├── src/main/java/        # Các module: auth, user, product, cart, checkout, coupon, order, review, wishlist, chat, dashboard, common
│   ├── src/main/resources/   # application.yml
│   └── src/test/java/        # 38 lớp kiểm thử tự động (JUnit 5 + MockMvc + H2)
├── frontend/                 # React + TypeScript + Vite SPA
│   ├── src/                  # api/, components/, pages/, routes/, styles/
│   └── tests/                # 24 file kiểm thử tự động (node --test)
├── database/
│   ├── schema/               # 01_schema_21_tables_mysql8.sql, 02_kiem_tra_schema_sau_khi_tao.sql
│   ├── migrations/           # Các script SQL nâng cấp lược đồ (parent_id, country, vnpay, momo, wishlists...)
│   └── seeds/                # Dữ liệu catalog & hình ảnh thực tế (02_phongvu_laptops_seed.sql, 03_phongvu_catalog_seed.sql)
├── docs/                     # Tài liệu đặc tả chuẩn: requirements/, architecture/, design/, diagrams/, team/
├── scripts/                  # validate_diagrams.py (kiểm tra tính hợp lệ các sơ đồ UML/PlantUML)
├── .env.example              # Mẫu biến môi trường (không chứa secret thật)
└── start_all.bat             # Khởi chạy nhanh Backend + Frontend trên Windows
```

---

## Hướng dẫn cài đặt và chạy dự án

### 1. Yêu cầu môi trường
- **JDK 17** trở lên (không cần cài sẵn Maven vì `backend/mvnw.cmd` tự tải Maven Wrapper).
- **Node.js** (khuyến nghị LTS/v20+) và **npm**.
- **MySQL 8.0** đang chạy tại cổng `3306`.

### 2. Cấu hình lần đầu
1. Sao chép `.env.example` thành `.env.local` ở thư mục gốc dự án và điền thông tin máy cục bộ:
   - **Bắt buộc:** `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`.
   - **Tùy chọn theo tính năng:** `CLOUDINARY_*` (upload ảnh), `MAIL_*` (gửi OTP Gmail), `VNPAY_*` & `MOMO_*` (thanh toán Sandbox), `GEMINI_API_KEY` (Chatbox AI — nếu để trống hệ thống dùng chế độ fallback an toàn).
2. Cài đặt thư viện Frontend:
   ```powershell
   npm --prefix frontend ci
   ```
3. Khởi tạo cơ sở dữ liệu & dữ liệu sản phẩm mẫu (tùy chọn nạp từ SQL nếu cần dữ liệu catalog Phong Vũ đầy đủ):
   - Chạy lần lượt `database/schema/01_schema_21_tables_mysql8.sql`, các file trong `database/migrations/` và file seed trong `database/seeds/`.
   - Backend cũng bật `spring.jpa.hibernate.ddl-auto=update` và tự tạo database `tech_store` nếu chưa tồn tại.

### 3. Khởi chạy hệ thống
- **Cách 1 (Khởi chạy nhanh trên Windows):**
  ```powershell
  Start-Process .\start_all.bat
  ```
- **Cách 2 (Nạp đầy đủ mọi biến từ `.env.local` qua PowerShell để dùng trọn vẹn Cloudinary, VNPay, MoMo, Gemini AI):**
  ```powershell
  # Terminal 1 — Backend (http://localhost:8080)
  Get-Content .env.local | Where-Object { $_ -match "^[A-Za-z0-9_]+=" } | ForEach-Object {
    $k, $v = $_ -split "=", 2
    [Environment]::SetEnvironmentVariable($k, $v.Trim().Trim('"').Trim("'"), "Process")
  }
  cd backend
  .\mvnw.cmd spring-boot:run

  # Terminal 2 — Frontend (http://localhost:5173)
  npm --prefix frontend run dev
  ```

---

## Tài khoản mẫu (khi `app.demo.enabled=true`)

Khi khởi động Backend ở môi trường phát triển, `DemoDataInitializer` tự động đồng bộ các tài khoản phục vụ kiểm thử:

| Vai trò | Email | Số điện thoại | Mật khẩu mặc định |
| --- | --- | --- | --- |
| `ROLE_ADMIN` | `admin@techstore.vn` | `0901234567` | `Admin@123` |
| `ROLE_STAFF` | `staff@techstore.vn` | `0902345678` | `Staff@123` |
| `ROLE_CUSTOMER` | `customer@techstore.vn` | — | `Customer@123` |
| `LOCKED` (test khóa) | `locked@techstore.vn` | `0909999999` | — |

---

## Kiểm thử & Xác minh

- **Kiểm thử Backend** (chạy độc lập bằng H2 in-memory, không cần MySQL):
  ```powershell
  cd backend
  .\mvnw.cmd test
  ```
  *(Bộ kiểm thử gồm **38 lớp test / 272 testcase** bao phủ API, bảo mật RBAC, thanh toán và xử lý đồng thời concurrency).*

- **Kiểm thử & Build Frontend:**
  ```powershell
  npm --prefix frontend test
  npm --prefix frontend run build
  npm --prefix frontend run lint
  ```
  *(Bộ kiểm thử gồm **24 file / 117 testcase** kiểm tra API clients, tìm kiếm/validation, route guards và render SSR).*

- **Kiểm tra tài liệu sơ đồ PlantUML:**
  ```powershell
  py scripts/validate_diagrams.py
  ```

---

## Tài liệu tham chiếu nội bộ

- [Ma trận 22 Use Case](docs/requirements/UC_MATRIX.md) & [Quy tắc nghiệp vụ](docs/requirements/BUSINESS_RULES.md)
- [Đặc tả REST API](docs/architecture/API_CONTRACT.md) & [Thiết kế Cơ sở dữ liệu](docs/architecture/DATABASE.md)
- [Hệ thống thiết kế giao diện](docs/design/DESIGN_SYSTEM.md) & [Bản đồ màn hình](docs/design/SCREEN_MAP.md)
- [Mục lục sơ đồ UML / Sequence / ERD](docs/diagrams/DIAGRAM_INDEX.md) & [Nhật ký quyết định kiến trúc (ADR)](docs/team/DECISIONS.md)

---

## Bảo mật

Không commit `.env.local` hoặc bất kỳ secret thật nào (`DB_PASSWORD`, `JWT_SECRET`, `CLOUDINARY_API_SECRET`, `MAIL_PASSWORD`, `VNPAY_HASH_SECRET`, `MOMO_SECRET_KEY`, `GEMINI_API_KEY`) vào lịch sử Git.
