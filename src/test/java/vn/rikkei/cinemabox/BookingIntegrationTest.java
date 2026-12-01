package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.booking.BookingRequest;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.common.ApiError;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createTestShowtime(long price, int availableSeats) {
        Movie movie = movieRepository.findById(1L).orElseThrow();
        Room room = roomRepository.findById(1L).orElseThrow();
        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setRoom(room);
        showtime.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0));
        showtime.setPrice(price);
        showtime.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(showtime);
    }

    @Test
    void datVeThanhCong_khachStandard() {
        Showtime showtime = createTestShowtime(80_000L, 20);
        BookingRequest request = new BookingRequest(2L, showtime.getId(), 2);

        ResponseEntity<BookingResponse> response = restTemplate.postForEntity(
                "/api/bookings", request, BookingResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        BookingResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.id()).isNotNull();
        assertThat(body.customerId()).isEqualTo(2L);
        assertThat(body.showtimeId()).isEqualTo(showtime.getId());
        assertThat(body.quantity()).isEqualTo(2);
        assertThat(body.totalAmount()).isEqualTo(160_000L);
        assertThat(body.status()).isEqualTo("CONFIRMED");
        assertThat(body.paymentRef()).startsWith("PAY-");
        assertThat(body.createdAt()).isNotNull();

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(updated.getAvailableSeats()).isEqualTo(18);
    }

    @Test
    void datVeThanhCong_khachGoldGiam5PhanTramVaLamTronXuong() {
        // 10_001 * 1 * 0.95 = 9_500.95 -> làm tròn xuống tới đồng là 9_500
        Showtime showtime = createTestShowtime(10_001L, 10);
        BookingRequest request = new BookingRequest(1L, showtime.getId(), 1);

        ResponseEntity<BookingResponse> response = restTemplate.postForEntity(
                "/api/bookings", request, BookingResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().totalAmount()).isEqualTo(9_500L);
        assertThat(response.getBody().status()).isEqualTo("CONFIRMED");
    }

    @Test
    void datVeThatBai_validationFailed() {
        List<BookingRequest> invalidRequests = List.of(
                new BookingRequest(null, 1L, 2),
                new BookingRequest(2L, null, 2),
                new BookingRequest(2L, 1L, null),
                new BookingRequest(2L, 1L, 0),
                new BookingRequest(2L, 1L, -1),
                new BookingRequest(2L, 1L, 6)
        );

        for (BookingRequest req : invalidRequests) {
            ResponseEntity<ApiError> response = restTemplate.postForEntity(
                    "/api/bookings", req, ApiError.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().status()).isEqualTo(400);
            assertThat(response.getBody().error()).isEqualTo("VALIDATION_FAILED");
            assertThat(response.getBody().path()).isEqualTo("/api/bookings");
        }
    }

    @Test
    void datVeThatBai_khongTimThayKhachHoacSuatChieu() {
        ResponseEntity<ApiError> missingCustomer = restTemplate.postForEntity(
                "/api/bookings", new BookingRequest(9999L, 1L, 1), ApiError.class);
        assertThat(missingCustomer.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingCustomer.getBody()).isNotNull();
        assertThat(missingCustomer.getBody().error()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiError> missingShowtime = restTemplate.postForEntity(
                "/api/bookings", new BookingRequest(1L, 9999L, 1), ApiError.class);
        assertThat(missingShowtime.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingShowtime.getBody()).isNotNull();
        assertThat(missingShowtime.getBody().error()).isEqualTo("NOT_FOUND");
    }

    @Test
    void datVeThatBai_khongDuGhe_khongThayDoiDuLieu() {
        Showtime showtime = createTestShowtime(80_000L, 2);
        long bookingsBefore = bookingRepository.count();

        ResponseEntity<ApiError> response = restTemplate.postForEntity(
                "/api/bookings", new BookingRequest(2L, showtime.getId(), 3), ApiError.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(409);
        assertThat(response.getBody().error()).isEqualTo("NOT_ENOUGH_SEATS");

        Showtime unchanged = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(unchanged.getAvailableSeats()).isEqualTo(2);
        assertThat(bookingRepository.count()).isEqualTo(bookingsBefore);
    }

    @Test
    void datVeThatBai_thanhToanBiTuChoi_hoanTacDuLieu() {
        // 250_000 * 5 = 1_250_000 > 1_000_000 (FakePaymentGateway từ chối)
        Showtime showtime = createTestShowtime(250_000L, 10);

        ResponseEntity<ApiError> response = restTemplate.postForEntity(
                "/api/bookings", new BookingRequest(2L, showtime.getId(), 5), ApiError.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(402);
        assertThat(response.getBody().error()).isEqualTo("PAYMENT_FAILED");

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(after.getAvailableSeats()).isEqualTo(10);

        Integer confirmedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtime.getId());
        assertThat(confirmedCount).isZero();
    }

    @Test
    void huyVeThanhCong_vaHuyLaiTra409InvalidState() {
        Showtime showtime = createTestShowtime(90_000L, 10);
        ResponseEntity<BookingResponse> created = restTemplate.postForEntity(
                "/api/bookings", new BookingRequest(2L, showtime.getId(), 3), BookingResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        BookingResponse booked = created.getBody();
        assertThat(booked).isNotNull();
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(7);

        ResponseEntity<BookingResponse> cancelled = restTemplate.postForEntity(
                "/api/bookings/" + booked.id() + "/cancel", HttpEntity.EMPTY, BookingResponse.class);
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody()).isNotNull();
        assertThat(cancelled.getBody().id()).isEqualTo(booked.id());
        assertThat(cancelled.getBody().status()).isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().quantity()).isEqualTo(3);
        assertThat(cancelled.getBody().paymentRef()).isEqualTo(booked.paymentRef());
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        // Huỷ lại lần 2 -> 409 INVALID_STATE, không cộng thêm ghế
        ResponseEntity<ApiError> secondCancel = restTemplate.postForEntity(
                "/api/bookings/" + booked.id() + "/cancel", HttpEntity.EMPTY, ApiError.class);
        assertThat(secondCancel.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(secondCancel.getBody()).isNotNull();
        assertThat(secondCancel.getBody().error()).isEqualTo("INVALID_STATE");
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        // Huỷ vé không tồn tại -> 404 NOT_FOUND
        ResponseEntity<ApiError> missing = restTemplate.postForEntity(
                "/api/bookings/999999/cancel", HttpEntity.EMPTY, ApiError.class);
        assertThat(missing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missing.getBody()).isNotNull();
        assertThat(missing.getBody().error()).isEqualTo("NOT_FOUND");
    }

    @Test
    void rangBuocCoSoDuLieu_availableSeatsKhongTheAm() {
        Showtime showtime = createTestShowtime(80_000L, 5);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void nhieuLuongDatVeCungLuc_khongBanVuotGheVaDuLieuKhop() throws Exception {
        int initialSeats = 10;
        int totalThreads = 15;
        Showtime showtime = createTestShowtime(100_000L, initialSeats);

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            long customerId = (i % 2 == 0) ? 2L : 4L;
            Callable<ResponseEntity<String>> task = () -> {
                ready.countDown();
                start.await();
                return restTemplate.postForEntity(
                        "/api/bookings",
                        new BookingRequest(customerId, showtime.getId(), 1),
                        String.class);
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int createdCount = 0;
        int notEnoughCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get();
            if (res.getStatusCode() == HttpStatus.CREATED) {
                createdCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                notEnoughCount++;
                assertThat(res.getBody()).contains("NOT_ENOUGH_SEATS");
            } else {
                throw new AssertionError("Unexpected status: " + res.getStatusCode() + " body=" + res.getBody());
            }
        }
        pool.shutdown();

        assertThat(createdCount).isEqualTo(10);
        assertThat(notEnoughCount).isEqualTo(5);

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(after.getAvailableSeats()).isZero();

        Map<String, Object> summary = jdbcTemplate.queryForMap(
                "SELECT COUNT(*) AS cnt, COALESCE(SUM(quantity), 0) AS qty FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                showtime.getId());
        assertThat(((Number) summary.get("cnt")).intValue()).isEqualTo(10);
        assertThat(((Number) summary.get("qty")).intValue()).isEqualTo(10);

        Integer missingPaymentRef = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND (payment_ref IS NULL OR payment_ref = '')",
                Integer.class, showtime.getId());
        assertThat(missingPaymentRef).isZero();
    }

    @Test
    void nhieuLuongDatVeDongThoi_lanThanhToanThatBai_maTraVeVaDuLieuDung() throws Exception {
        // Giá 210_000, 5 ghế:
        // - Khách STANDARD (id=2) đặt 5 vé -> 1_050_000 > 1_000_000 -> bị từ chối 402 (hoặc 409 nếu đã hết ghế)
        // - Khách GOLD (id=1) đặt 5 vé -> 997_500 <= 1_000_000 -> PHẢI đặt được 201!
        Showtime showtime = createTestShowtime(210_000L, 5);
        int failThreads = 4;
        int totalThreads = failThreads + 1;

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> failFutures = new ArrayList<>();

        for (int i = 0; i < failThreads; i++) {
            failFutures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return restTemplate.postForEntity(
                        "/api/bookings",
                        new BookingRequest(2L, showtime.getId(), 5),
                        String.class);
            }));
        }

        Future<ResponseEntity<String>> goldFuture = pool.submit(() -> {
            ready.countDown();
            start.await();
            return restTemplate.postForEntity(
                    "/api/bookings",
                    new BookingRequest(1L, showtime.getId(), 5),
                    String.class);
        });

        ready.await();
        start.countDown();

        ResponseEntity<String> goldRes = goldFuture.get();
        assertThat(goldRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(goldRes.getBody()).contains("\"status\":\"CONFIRMED\"").contains("\"totalAmount\":997500");

        for (Future<ResponseEntity<String>> f : failFutures) {
            ResponseEntity<String> res = f.get();
            assertThat(res.getStatusCode()).isIn(HttpStatus.PAYMENT_REQUIRED, HttpStatus.CONFLICT);
            if (res.getStatusCode() == HttpStatus.PAYMENT_REQUIRED) {
                assertThat(res.getBody()).contains("PAYMENT_FAILED");
            } else {
                assertThat(res.getBody()).contains("NOT_ENOUGH_SEATS");
            }
        }
        pool.shutdown();

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(after.getAvailableSeats()).isZero();

        List<Booking> confirmed = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()) && "CONFIRMED".equals(b.getStatus()))
                .toList();
        assertThat(confirmed).hasSize(1);
        assertThat(confirmed.get(0).getCustomer().getId()).isEqualTo(1L);
        assertThat(confirmed.get(0).getPaymentRef()).startsWith("PAY-");
    }
}

