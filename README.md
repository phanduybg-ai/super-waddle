# VN2000 Survey v1.1 (Android App)

Ứng dụng khảo sát thực địa 2D chạy trên Android, mặc định hệ tọa độ **VN-2000 Lai Châu (KTT 103°00', Múi 3°)** kèm đầy đủ 63 tỉnh thành và múi 6°.

## Tính năng chính
1. **Bản đồ 2D + Tùy chọn Đường đồng mức:**
   - 6 lớp nền: Google Vệ tinh, Google Vệ tinh + Nhãn, Google Địa hình + Đồng mức, OpenTopoMap (đồng mức chi tiết), Google Đường bộ, OpenStreetMap.
   - Nút **Đường đồng mức** (biểu tượng ngọn núi bên phải): bấm 1 lần để bật/tắt lớp phủ đồng mức chồng lên ảnh vệ tinh; nhấn giữ nút để đổi nguồn đồng mức (OpenTopoMap / Google Địa hình) và độ đậm nhạt (35%–100%).
   - Tải vùng bản đồ Offline dùng ngoài rừng núi mất sóng.
2. **Chụp ảnh hiện trường đóng dấu thông tin + Tiền tố tên file tự nhập:**
   - Nút **Camera xanh** ngay bên phải bản đồ (hoặc trong mục Chấm điểm).
   - In trực tiếp lên nền ảnh: Thời gian, Tọa độ VN-2000 (X, Y, H), WGS84, Địa điểm (tự động lấy hoặc gõ tay) và Ghi chú.
   - Tên file tự động theo tiền tố người dùng nhập: `<TienTo>_001_yyyyMMdd_HHmmss.jpg`, lưu thẳng vào Thư viện ảnh máy (`Pictures/VN2000Survey`) để gửi Zalo ngay và tự động chấm điểm mốc trên bản đồ.
3. **Tracking tự vẽ tuyến chạy ngầm:**
   - Tắt màn hình bỏ túi vẫn ghi tuyến liên tục, có lọc khoảng cách/thời gian/sai số GPS.
4. **Đo đạc & Nhập/Xuất 3 định dạng:**
   - Đo chiều dài & diện tích (m², ha) theo mặt phẳng VN-2000.
   - Nhập / Xuất: AutoCAD (`.dxf` R12), Google Earth (`.kml`, `.kmz` kèm ảnh đã đóng dấu), Excel (`.csv` UTF-8).

## Cách tạo file .APK miễn phí bằng GitHub (không cần cài phần mềm lập trình)
1. Giải nén file `VN2000SurveyApp_v1.1.zip`.
2. Đăng nhập **https://github.com** -> bấm dấu **+** góc trên phải -> **New repository** -> đặt tên (ví dụ `vn2000-survey`) -> bấm **Create repository**.
3. Bấm dòng **uploading an existing file**.
4. Mở vào **bên trong** thư mục `VN2000SurveyApp` (nơi thấy thư mục `.github`, `app`, file `build.gradle.kts`...) -> nhấn **Ctrl + A** để chọn toàn bộ -> kéo thả vào khung trên GitHub -> đợi tải lên xong -> bấm **Commit changes**.
5. Chuyển sang tab **Actions** ở thanh menu trên -> đợi 3–5 phút đến khi dòng **Build VN2000 Survey APK** hiện dấu tích xanh.
6. Bấm vào dòng đó -> kéo xuống mục **Artifacts** -> bấm **VN2000-Survey-APK** để tải file `.zip` chứa `VN2000_Survey_v1.1.apk`, chép vào điện thoại Android và bấm cài đặt!
