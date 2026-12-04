# LabAccess — Cardline (mẫu 01)

Bộ logo được chọn từ `docs/design/brand/cardline/` tại thư mục gốc dự án.

- `icon-teal.svg`: hình học gốc cho `UiBrand.mark()`. JavaFX dùng `SVGPath` cùng hình học,
  không cần thư viện đọc SVG; nếu đổi mẫu, cập nhật cả SVG và đường `CARDLINE` trong `UiBrand`.
- `icon-{16,24,32,48,64,128,256,512}.png`: ảnh RGBA dùng cho icon cửa sổ JavaFX.
- `labaccess.ico`: icon Windows nhiều kích thước, dành cho đóng gói/shortcut khi cần;
  launcher Java hiện tại dùng các PNG qua `Stage.getIcons()`.
- `logo-primary.svg`, `logo-white.svg`, `logo-mono.svg`: logo ngang có chữ dạng vector.
- `icon-white.svg`, `icon-mono.svg`, `app-icon.svg`: các biến thể biểu tượng.

Teal `#0B7A6B`, Ink `#10242C`, White `#FFFFFF`. Giữ nguyên tỷ lệ và nền trong suốt.
Header dùng biểu tượng vector kết hợp nhãn chữ theo font giao diện hiện có.

`UiTheme.apply()` gắn icon cho cửa sổ, kể cả khi Scene chưa được gán vào Stage.
`UiDialogs.attach()` gắn icon cho các dialog khi hiển thị.

Kiểm tra: `BrandPresentationVerify` chụp Staff login, Staff workspace, Kiosk và Virtual Reader
ở chiều rộng thường và hẹp; đồng thời kiểm tra màu nét, icon đủ kích thước,
nền trong suốt và việc giữ icon khi thay root của Scene. Bài kiểm tra không đăng nhập,
không kết nối thẻ và không gọi backend.
