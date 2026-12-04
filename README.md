# LabAccess — SmartCard

LabAccess là hệ thống quản lý quyền sử dụng phòng lab bằng thẻ thông minh. Dự án kết hợp ứng dụng desktop, Java Card applet và backend để hỗ trợ các quy trình dành cho sinh viên và nhân viên.

## Thành phần

- **Applet:** xử lý dữ liệu và giao dịch trên thẻ.
- **Desktop:** giao diện JavaFX cho nhân viên và kiosk, kèm Virtual Reader phục vụ phát triển và kiểm thử.
- **Backend:** API và cơ sở dữ liệu cho tài khoản nhân viên, thẻ, hồ sơ và lịch sử hoạt động.

## Chức năng chính

- Đăng ký thẻ và quản lý hồ sơ sinh viên.
- Nhân viên xác thực để thực hiện thao tác được phân quyền.
- Ghi nhận hoạt động và giao dịch sử dụng phòng lab trên thẻ.
- Cung cấp giao diện cho nhân viên, kiosk và công cụ mô phỏng phục vụ phát triển.

## Công nghệ

Java Card, JavaFX, NestJS, PostgreSQL, Maven và Node.js.

## Applet hiện hành

Desktop và Simulator dùng một bản applet hiện hành, không có chế độ chọn applet cũ/mới. Ảnh trên thẻ là JPEG màu `180 × 240`, tối đa 12 KiB; không còn đường ảnh RAW8. Xem [hợp đồng applet hiện hành](docs/design/current-applet.md).

Lưu ý: build lại không cập nhật applet đã cài trong EEPROM. Thẻ đang chạy applet cũ cần được nạp lại hoặc tạo mới theo quy trình; không tự reset dữ liệu thẻ đã phát hành.

## Bắt đầu

Dự án hướng tới môi trường Windows. Cấu hình các công cụ phát triển cần thiết và thiết lập biến môi trường trước khi chạy. Các lệnh hỗ trợ nằm trong thư mục `cmd/`; cấu hình Backend nằm trong `backend/`.

Không đưa mật khẩu, khóa hoặc thông tin bí mật vào mã nguồn hay repository.
