# Bài làm CinemaBox – Database + Backend

Họ tên: Trần Thị Khánh Huyền
Mã sinh viên:
Lớp: HNCNTT3

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/movies/{id}/showtimes
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Phần SQL (i1–i3, f1–f3) và endpoint `GET /api/movies/{id}/showtimes` giữ nguyên từ Pha 1; phần API khách hàng và `GlobalExceptionHandler` được rà soát, hoàn thiện và bổ sung handler lỗi ở Pha 2.

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Chọn **khoá bi quan (`LockModeType.PESSIMISTIC_WRITE` / `SELECT ... FOR UPDATE`)** thông qua `ShowtimeRepository.findByIdForUpdate` bên trong `@Transactional` của `BookingService.create`. Khi có nhiều request cùng đặt một suất chiếu, DB sẽ khoá dòng suất chiếu tương ứng và tuần tự hoá các giao dịch qua bước kiểm tra `availableSeats`, gọi `PaymentGateway.charge()` (~80 ms) và trừ ghế; cấu hình `LOCK_TIMEOUT=10000` của H2 đảm bảo các luồng chờ không bị timeout. Nhờ giữ khoá trong transaction, nếu một luồng bị lỗi thanh toán thì transaction rollback trước khi nhả khoá nên luồng hợp lệ đến cùng lúc không bị từ chối nhầm `409`, đồng thời `schema.sql` có thêm `CONSTRAINT ck_showtimes_seats CHECK (available_seats >= 0)` bảo vệ ở tầng DB. Cơ chế này đã được kiểm chứng bằng 2 test đồng thời (`ExecutorService` + `CountDownLatch`) trong `BookingIntegrationTest` với `15` luồng đặt suất `10` ghế và `5` luồng hợp lệ chạy cùng `3` luồng thanh toán lỗi trên suất `5` ghế.

### Cách bạn hoàn tác khi thanh toán lỗi

`BookingService.create` chạy trong `@Transactional` của Spring; trong hàm, bước gọi `paymentGateway.charge(customerId, totalAmount)` được thực hiện trước khi trừ `availableSeats` và trước khi `bookingRepository.saveAndFlush(booking)`. Khi số tiền lớn hơn `1.000.000` đồng, `FakePaymentGateway` ném `PaymentFailedException` (một `RuntimeException`), khiến Spring tự động đánh dấu rollback toàn bộ transaction. Mọi thay đổi chưa commit trong persistence context đều bị huỷ, nên `available_seats` giữ nguyên, không có bản ghi `Booking` trạng thái `CONFIRMED` nào được lưu, và `GlobalExceptionHandler` chuyển ngoại lệ thành HTTP `402 PAYMENT_FAILED` theo đúng định dạng `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- **`BookingIntegrationTest`** (`src/test/java/vn/rikkei/cinemabox/BookingIntegrationTest.java`):
  1. `thanhToanBiTuChoi_tra402_giuNguyenGheVaKhongCoBookingConfirmed`: đặt vượt hạn mức `1.000.000` đồng -> trả `402 PAYMENT_FAILED`, `availableSeats` giữ nguyên `10`, không có booking `CONFIRMED` mới.
  2. `khongDuGhe_tra409_duLieuKhongDoi`: đặt `3` vé khi suất còn `2` ghế -> trả `409 NOT_ENOUGH_SEATS`, `availableSeats` giữ nguyên `2`, không tạo booking.
  3. `quantityKhongHopLe_tra400ValidationFailed`: gửi `quantity = 0` và `quantity = 6` -> trả `400 VALIDATION_FAILED` với `details[0].field = "quantity"`.
  4. `datVeKhachGold_giam5PhanTramLamTronXuong`: khách `GOLD` đặt `2` vé giá `99.999` -> trả `201`, `totalAmount = 189.998` (giảm 5%, làm tròn xuống bằng số nguyên `long`), trạng thái `CONFIRMED`, còn `8` ghế.
  5. `datVeDongThoi_khongBanVuotVaBaoToanSoGhe`: `15` luồng dùng `ExecutorService + CountDownLatch` cùng đặt suất `10` ghế -> đúng `10` luồng `201`, `5` luồng `409`, `availableSeats >= 0` và `10 == availableSeats + tổng quantity CONFIRMED`.
  6. `datVeDongThoiLanThanhToanLoi_khongTuChoiNham`: `5` luồng hợp lệ (`quantity = 1`) chạy đồng thời với `3` luồng thanh toán lỗi (`quantity = 4`) trên suất `5` ghế -> cả `5` luồng hợp lệ đều thành công `201`, không bị từ chối nhầm, `availableSeats == 0`.
  7. `huyVeConfirmed_traGhe_vaHuyLanHaiTra409`: gọi `POST /api/bookings/{id}/cancel` chuyển sang `CANCELLED` và hoàn `2` ghế về `6`; gọi lại lần 2 trả `409 INVALID_STATE`.
- **`CustomerAndShowtimeIntegrationTest`** (`src/test/java/vn/rikkei/cinemabox/CustomerAndShowtimeIntegrationTest.java`):
  1. `showtimesPhimKhongTonTai_tra404`: gọi `GET /api/movies/9999/showtimes` -> trả `404 NOT_FOUND`.
  2. `taoKhachHang_saiValidationVaTrungEmail`: gửi `phone = "0123456789"`, `memberLevel = "VIP"` -> `400 VALIDATION_FAILED`; tạo hợp lệ không truyền `memberLevel` -> `201` mặc định `STANDARD`; tạo trùng email -> `409 CONFLICT`.
  3. `danhSachKhachHang_thamSoSaiTra400`: gọi `page=-1`, `size=26`, `page=abc`, `memberLevel=VIP` và `/api/customers/abc` -> đều trả `400 BAD_REQUEST`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Review lời giải Mục 4.1 (SQL i1–i3, `GET /api/movies/{id}/showtimes`), 4.2 (SQL f1–f3, API khách hàng) và `GlobalExceptionHandler`. | Giữ nguyên 6 câu SQL và endpoint `GET /api/movies/{id}/showtimes`; hoàn thiện lại gói `customer` (`memberLevel` dạng `String + @Pattern`), thêm handler `HandlerMethodValidationException`, `ConstraintViolationException`, `DataIntegrityViolationException` vào `GlobalExceptionHandler`. | **Giữ** lọc ngày bằng `>=` và `<`, ràng buộc `CHECK/UNIQUE/FK` của `refunds`, và `memberLevel` dạng `String + @Pattern` để trả `400 VALIDATION_FAILED` có `details`; **sửa** `GlobalExceptionHandler` để đầu vào sai hoặc trùng email do race condition không rơi xuống `500`. Kiểm chứng bằng H2 shell (6 file SQL) và `CustomerAndShowtimeIntegrationTest`. |
| 2 | Thiết kế `POST /api/bookings` an toàn đồng thời, giảm giá 5% cho `GOLD`, hoàn tác khi `FakePaymentGateway` lỗi, thêm `POST /api/bookings/{id}/cancel` và `CHECK` trong `schema.sql`. | So sánh `UPDATE` nguyên tử, `PESSIMISTIC_WRITE` và `@Version`; chọn `PESSIMISTIC_WRITE` trong `@Transactional`, tính `(rawTotal * 95L) / 100L` bằng số nguyên `long`, bổ sung `NotEnoughSeatsException` (`409`), `InvalidStateException` (`409`), `PaymentFailedException` (`402`). | **Giữ** `PESSIMISTIC_WRITE` vì không trừ nhầm hay từ chối nhầm khi có luồng thanh toán lỗi đồng thời; **bỏ** hướng `@Version` + retry vì có thể gọi `charge()` nhiều lần gây lãng phí khi xung đột. Đã kiểm chứng logic rollback và đồng thời qua `./gradlew test`. |
| 3 | Viết bộ test JUnit 5 (`@SpringBootTest` + `MockMvc`) cho đặt vé, huỷ vé, validation, đồng thời không sửa `TuKiemTraTest`. | Tạo 2 file test mới dùng dữ liệu cô lập theo từng test (tạo `Movie`, `Room`, `Showtime`, `Customer` riêng bằng `UUID`) và dùng `ExecutorService + CountDownLatch` để giả lập tranh chấp. | **Giữ** cách tạo dữ liệu độc lập theo từng test để không đụng `TuKiemTraTest` và không phụ thuộc thứ tự chạy; **sửa** assertion cho luồng lỗi trong `datVeDongThoiLanThanhToanLoi_khongTuChoiNham` thành chấp nhận `402` hoặc `409` (khi các luồng hợp lệ kịp lấy ghế trước thì luồng lỗi gặp `409` trước lúc thanh toán). Kiểm chứng `./gradlew test` đạt 12/12 test xanh. |
