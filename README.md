# AI Study Mentor

Ứng dụng Android học tập bằng Kotlin XML Views / View Binding, Firebase Auth / Firestore và máy chủ Gemini chạy trên máy tính.

## Cấu hình bản mã nguồn

Repo chứa bản mã nguồn 1.2.0. Để build từ một bản clone, lấy `google-services.json`
từ Firebase project của bạn cho application ID `com.aistudementor` và đặt tại `app/`.
Bật Email/Password trong Firebase Authentication, cấu hình Firestore và dùng cấu hình
`firebase.free.json` cùng `firestore.free.rules` cho bản free cloud. Cấu hình Gemini trên
máy chạy server bằng `Setup-Gemini.cmd`. Tệp Firebase riêng, khóa, APK và dữ liệu QA
được giữ bên ngoài repo.

## Chạy app

1. Build bằng `gradlew.bat :app:assembleCloud` hoặc dùng Run → app trong Android Studio để cài bản debug.
2. Mở `Start-AI.cmd` và giữ máy chủ hoạt động khi chat hoặc gửi ảnh.
3. Trong Chat với AI → Kết nối: Android Emulator dùng `http://10.0.2.2:8787`; điện thoại qua USB dùng `http://127.0.0.1:8787`. Kết nối USB trước khi mở server để script thiết lập adb reverse.

Máy chủ dùng `gemini-3.5-flash-lite`. Đã xác minh chat chữ, đọc ảnh và hội thoại nối tiếp qua Firebase Auth thật. Hạn mức phụ thuộc dự án Gemini.

Khóa API nằm riêng trong `.env.local` trên máy chủ. Nếu cần cấu hình lại, mở `Setup-Gemini.cmd`, mở URL được in ra rồi lưu bằng biểu mẫu; không dán khóa vào chat hoặc đưa vào APK.

Giao diện mặc định dùng English. Bản **1.2.0** có nút **EN / VI** ở góc phải thanh trên của mọi màn hình. Bạn cũng có thể đổi tại **Profile → Settings → Language** (hoặc **Cá nhân → Cài đặt → Ngôn ngữ**). Lựa chọn được lưu sau khi đóng/mở ứng dụng. Nội dung câu hỏi, câu trả lời và lịch sử đã lưu được giữ nguyên.

Khi chạy từ Android Studio, chọn cấu hình **app** rồi bấm **Run** để build và cài bản debug mới. Bản debug xuất ra tại `app/build/outputs/apk/debug/app-debug.apk`; bản sao để cài trực tiếp nằm ở `releases/AIStudyMentor-debug.apk`. Trong Profile có số phiên bản để đối chiếu với app đang cài.

## Library

Mỗi câu hỏi có phản hồi AI thành công được tự lưu kèm lời giải vào Library trên thiết bị, rồi đồng bộ lên cloud. Khi mở Library, app cũng đưa các hội thoại cũ vào thư viện mà không gọi lại AI. Bạn có thể tìm trong câu hỏi và lời giải, đánh dấu để ôn tập, hoặc đổi môn trong trang chi tiết.

Chọn **Download library for offline reading** khi có mạng để tải nội dung về. Câu hỏi, lời giải, bookmark và môn đã chọn được giữ sau khi mở lại app; thay đổi ngoại tuyến được đồng bộ khi mở Library có mạng. Ảnh chat vẫn nằm trên thiết bị đã gửi ảnh; ảnh không có trên thiết bị khác sẽ được ghi rõ.

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `app/` | Source và kiểm thử Android |
| `server/` | Máy chủ Gemini, cấu hình khóa và kiểm thử |
| `admin/` | Source trang quản trị React / TypeScript |
| `functions/` | Source backend Firebase Functions và kiểm thử |
| `scripts/` | Chạy server và dọn build/cache |

## Phát triển

Cần Node.js 20+, pnpm, JDK 17 và Android SDK:

```powershell
pnpm install --ignore-scripts
pnpm test:chat
pnpm test:library-rules
./gradlew.bat :app:assembleCloud --offline
```

Dọn file phát sinh, giữ source, thư viện, khóa và APK mới nhất:

```powershell
./scripts/clean-project.ps1 -WhatIf
./scripts/clean-project.ps1
```
