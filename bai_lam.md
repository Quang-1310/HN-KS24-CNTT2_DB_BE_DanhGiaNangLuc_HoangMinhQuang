# Bài làm CinemaBox – Database + Backend

Họ tên:Hoàng Minh Quang
Mã sinh viên: PTIT-HN-153
Lớp: CNTT2

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/movies/{id}/showtimes
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate và xử lý lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Sử dụng **khoá bi quan (Pessimistic Write Lock)** thông qua `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate` (`SELECT ... FOR UPDATE` trong H2 chế độ MySQL với `LOCK_TIMEOUT=10000`) kết hợp ràng buộc DB `CHECK (available_seats >= 0)` trong `schema.sql`. Chọn cách này thay vì Optimistic Lock không retry vì khi các luồng đặt đồng thời và suất chiếu vẫn còn đủ ghế, các request hợp lệ vẫn chờ tuần tự theo khoá dòng để đặt thành công thay vì bị từ chối nhầm, đồng thời đảm bảo `available_seats` luôn nhất quán khi có luồng bị `PaymentFailedException`. Đã kiểm chứng bằng hai test đa luồng dùng `TestRestTemplate`, `ExecutorService` và `CountDownLatch` (`nhieuLuongDatVeCungLuc_khongBanVuotGheVaDuLieuKhop`, `nhieuLuongDatVeDongThoi_lanThanhToanThatBai_maTraVeVaDuLieuDung`) cùng test vi phạm ràng buộc DB (`rangBuocCoSoDuLieu_availableSeatsKhongTheAm`).

### Cách bạn hoàn tác khi thanh toán lỗi

Phương thức `BookingService.createBooking` được bọc trong `@Transactional`. Sau khi khoá dòng suất chiếu, kiểm tra đủ ghế và tính `totalAmount`, hệ thống gọi `PaymentGateway.charge(customerId, totalAmount)` khi vẫn giữ khoá trên suất chiếu; chỉ trừ `available_seats` và lưu `Booking` ở trạng thái `CONFIRMED` sau khi thanh toán thành công. Khi cổng thanh toán ném `PaymentFailedException` (một `RuntimeException`), Spring tự động rollback transaction, giải phóng khoá, `GlobalExceptionHandler` trả về HTTP `402 PAYMENT_FAILED`, còn `available_seats` giữ nguyên và không có bản ghi `CONFIRMED` nào được lưu.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Tệp: `src/test/java/vn/rikkei/cinemabox/BookingIntegrationTest.java`

- `datVeThanhCong_khachStandard`: Đặt vé hợp lệ cho khách `STANDARD`, kiểm tra mã `201`, tính đúng `totalAmount`, `status = CONFIRMED`, có `paymentRef` và `available_seats` giảm đúng số lượng.
- `datVeThanhCong_khachGoldGiam5PhanTramVaLamTronXuong`: Đặt vé cho khách `GOLD` với giá lẻ (`10.001`đ), kiểm tra giảm 5% và làm tròn xuống tới đồng (`9.500`đ).
- `datVeThatBai_validationFailed`: Gửi thiếu `customerId`/`showtimeId`/`quantity` hoặc `quantity` ngoài `[1, 5]` (`0`, `-1`, `6`), kiểm tra trả `400 VALIDATION_FAILED`.
- `datVeThatBai_khongTimThayKhachHoacSuatChieu`: Khách hàng hoặc suất chiếu không tồn tại, kiểm tra trả `404 NOT_FOUND`.
- `datVeThatBai_khongDuGhe_khongThayDoiDuLieu`: Đặt vượt số ghế còn lại, kiểm tra trả `409 NOT_ENOUGH_SEATS` và số ghế cùng số lượng booking không đổi.
- `datVeThatBai_thanhToanBiTuChoi_hoanTacDuLieu`: Đặt tổng tiền > `1.000.000`đ để `FakePaymentGateway` từ chối, kiểm tra trả `402 PAYMENT_FAILED`, `available_seats` giữ nguyên và không có vé `CONFIRMED` nào được tạo.
- `huyVeThanhCong_vaHuyLaiTra409InvalidState`: Kiểm tra `POST /api/bookings/{id}/cancel` trả `200`, chuyển `CONFIRMED` -> `CANCELLED`, hoàn lại `available_seats`; huỷ lại lần 2 trả `409 INVALID_STATE` và không cộng trùng ghế; huỷ vé không tồn tại trả `404 NOT_FOUND`.
- `rangBuocCoSoDuLieu_availableSeatsKhongTheAm`: Chạy câu lệnh `UPDATE` đưa `available_seats = -1` qua `JdbcTemplate`, kiểm tra DB ném `DataIntegrityViolationException` nhờ ràng buộc `CHECK (available_seats >= 0)`.
- `nhieuLuongDatVeCungLuc_khongBanVuotGheVaDuLieuKhop`: 15 luồng đồng thời đặt 1 vé vào suất chiếu có 10 ghế; kiểm tra đúng 10 request nhận `201`, 5 request nhận `409 NOT_ENOUGH_SEATS`, `available_seats = 0`, tổng vé `CONFIRMED` = 10 và đều có `payment_ref`.
- `nhieuLuongDatVeDongThoi_lanThanhToanThatBai_maTraVeVaDuLieuDung`: 4 luồng `STANDARD` đặt 5 vé (tổng > 1.000.000đ bị từ chối thanh toán) chạy đồng thời với 1 luồng `GOLD` đặt 5 vé (sau giảm giá <= 1.000.000đ) trên suất chiếu 5 ghế; kiểm tra luồng `GOLD` luôn đặt được `201`, các luồng kia nhận `402`/`409`, `available_seats = 0` và dữ liệu khớp tuyệt đối.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách chống bán vượt ghế khi nhiều luồng đặt vé cùng lúc và vẫn giữ đúng khi có giao dịch thanh toán lỗi | Dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `Showtime` trong `@Transactional` xuyên suốt bước kiểm tra ghế và gọi `PaymentGateway.charge` | **Giữ**, vì tránh được tình trạng request hợp lệ bị từ chối nhầm như Optimistic Lock không retry, đồng thời tránh luồng khác thấy thiếu ghế tạm thời khi một giao dịch đang thanh toán sắp thất bại. Đã kiểm chứng bằng test đồng thời `nhieuLuongDatVeDongThoi_lanThanhToanThatBai_maTraVeVaDuLieuDung` chạy xanh với `TestRestTemplate` |
| 2 | Cách tính giảm 5% cho hạng GOLD làm tròn xuống tới đồng | Dùng phép nhân số thực `double` rồi ép kiểu `(long) Math.floor(...)` hoặc dùng `BigDecimal` với `RoundingMode.FLOOR` | **Sửa** từ `double` sang `BigDecimal` (`base * 95 / 100`, `RoundingMode.FLOOR`) để tránh sai số dấu phẩy động và tràn số khi tính tiền nguyên. Đã kiểm chứng qua test `datVeThanhCong_khachGoldGiam5PhanTramVaLamTronXuong` |
| 3 | Cách đảm bảo ràng buộc `available_seats >= 0` và xử lý lỗi validation chung | Thêm `CHECK (available_seats >= 0)` trong `schema.sql` và bổ sung `@ExceptionHandler` cho `MethodArgumentNotValidException`, `HttpMessageNotReadableException`, `PaymentFailedException`, `NotEnoughSeatsException`, `InvalidBookingStateException` trong `GlobalExceptionHandler` | **Giữ** phần thêm `CHECK` trong `schema.sql` và các handler trong `GlobalExceptionHandler` để mọi lỗi trả đúng chuẩn `ApiError`; không thêm validate `@Min(1)` vào `customerId`/`showtimeId` để id không tồn tại trả đúng `404 NOT_FOUND` thay vì `400` |
