package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.booking.CreateBookingRequest;
import vn.rikkei.cinemabox.common.ApiError;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingApiTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createTestShowtime(long price, int availableSeats) {
        Movie movie = movieRepository.findById(1L).orElseThrow();
        Room room = roomRepository.findById(1L).orElseThrow();
        Showtime s = new Showtime();
        s.setMovie(movie);
        s.setRoom(room);
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 20, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    @Test
    void datVeThanhCongKhachStandardVaGiamGiaGoldLamTronXuong() {
        Showtime showtime = createTestShowtime(100_001L, 10);

        // Khách STANDARD (id=2): 100.001 * 2 = 200.002
        ResponseEntity<BookingResponse> stdRes = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, showtime.getId(), 2),
                BookingResponse.class);

        assertThat(stdRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(stdRes.getBody()).isNotNull();
        assertThat(stdRes.getBody().totalAmount()).isEqualTo(200_002L);
        assertThat(stdRes.getBody().status()).isEqualTo("CONFIRMED");
        assertThat(stdRes.getBody().paymentRef()).startsWith("PAY-");

        // Khách GOLD (id=1): 100.001 * 1 * 80% = 80.000,8 -> làm tròn xuống 80.000
        ResponseEntity<BookingResponse> goldRes = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(1L, showtime.getId(), 1),
                BookingResponse.class);

        assertThat(goldRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(goldRes.getBody()).isNotNull();
        assertThat(goldRes.getBody().totalAmount()).isEqualTo(80_000L);
        assertThat(goldRes.getBody().status()).isEqualTo("CONFIRMED");
        assertThat(goldRes.getBody().paymentRef()).startsWith("PAY-");

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(updated.getAvailableSeats()).isEqualTo(7);
    }

    @Test
    void datVeLoiValidationNotFoundVaKhongDuGhe() {
        // Thiếu trường / quantity ngoài [1..6] -> 400 VALIDATION_FAILED
        ResponseEntity<ApiError> invalidRes = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(null, 1L, 7),
                ApiError.class);
        assertThat(invalidRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidRes.getBody()).isNotNull();
        assertThat(invalidRes.getBody().error()).isEqualTo("VALIDATION_FAILED");
        assertThat(invalidRes.getBody().details()).hasSize(2);

        // Khách không tồn tại -> 404 NOT_FOUND
        ResponseEntity<ApiError> missingCustomer = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(9999L, 1L, 1),
                ApiError.class);
        assertThat(missingCustomer.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingCustomer.getBody().error()).isEqualTo("NOT_FOUND");

        // Suất chiếu không tồn tại -> 404 NOT_FOUND
        ResponseEntity<ApiError> missingShowtime = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, 9999L, 1),
                ApiError.class);
        assertThat(missingShowtime.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingShowtime.getBody().error()).isEqualTo("NOT_FOUND");

        // Không đủ ghế -> 409 NOT_ENOUGH_SEATS, không đổi DB
        Showtime tightShowtime = createTestShowtime(80_000L, 2);
        ResponseEntity<ApiError> notEnough = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, tightShowtime.getId(), 3),
                ApiError.class);
        assertThat(notEnough.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(notEnough.getBody().error()).isEqualTo("NOT_ENOUGH_SEATS");
        assertThat(showtimeRepository.findById(tightShowtime.getId()).orElseThrow().getAvailableSeats())
                .isEqualTo(2);
    }

    @Test
    void thanhToanBiTuChoiThiHoanTacDuLieu() {
        Showtime expensiveShowtime = createTestShowtime(250_000L, 12);
        long bookingsBefore = bookingRepository.count();

        // Khách STANDARD (id=2), 5 vé * 250.000 = 1.250.000 > hạn mức 1.000.000 -> PaymentFailedException
        ResponseEntity<ApiError> res = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, expensiveShowtime.getId(), 5),
                ApiError.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(res.getBody()).isNotNull();
        assertThat(res.getBody().status()).isEqualTo(402);
        assertThat(res.getBody().error()).isEqualTo("PAYMENT_FAILED");

        // Kiểm chứng dữ liệu đã hoàn tác: ghế nguyên vẹn, không phát sinh vé CONFIRMED
        Showtime after = showtimeRepository.findById(expensiveShowtime.getId()).orElseThrow();
        assertThat(after.getAvailableSeats()).isEqualTo(12);
        assertThat(bookingRepository.count()).isEqualTo(bookingsBefore);
    }

    @Test
    void huyVeThanhCongVaChongHuyLap() {
        Showtime showtime = createTestShowtime(90_000L, 10);
        ResponseEntity<BookingResponse> created = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, showtime.getId(), 3),
                BookingResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long bookingId = created.getBody().id();
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(7);

        // Huỷ lần 1 -> 200 CANCELLED, hoàn 3 ghế
        ResponseEntity<BookingResponse> cancelled = restTemplate.postForEntity(
                "/api/bookings/" + bookingId + "/cancel",
                null,
                BookingResponse.class);
        assertThat(cancelled.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelled.getBody()).isNotNull();
        assertThat(cancelled.getBody().status()).isEqualTo("CANCELLED");
        assertThat(cancelled.getBody().quantity()).isEqualTo(3);
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        // Huỷ lần 2 -> 409 INVALID_STATE, không hoàn ghế thêm
        ResponseEntity<ApiError> secondCancel = restTemplate.postForEntity(
                "/api/bookings/" + bookingId + "/cancel",
                null,
                ApiError.class);
        assertThat(secondCancel.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(secondCancel.getBody().error()).isEqualTo("INVALID_STATE");
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        // Huỷ vé không tồn tại -> 404 NOT_FOUND
        ResponseEntity<ApiError> notFound = restTemplate.postForEntity(
                "/api/bookings/99999/cancel",
                null,
                ApiError.class);
        assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(notFound.getBody().error()).isEqualTo("NOT_FOUND");
    }

    @Test
    void datVeDongThoiKhongBaoGioBanVuotSoGhe() throws Exception {
        int initialSeats = 10;
        Showtime showtime = createTestShowtime(100_000L, initialSeats);

        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return restTemplate.postForEntity(
                        "/api/bookings",
                        new CreateBookingRequest(2L, showtime.getId(), 2),
                        String.class);
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int createdCount = 0;
        int notEnoughCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            if (res.getStatusCode() == HttpStatus.CREATED) {
                createdCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                assertThat(res.getBody()).contains("NOT_ENOUGH_SEATS");
                notEnoughCount++;
            } else {
                throw new AssertionError("Mã trạng thái không mong đợi: " + res.getStatusCode() + " - " + res.getBody());
            }
        }
        pool.shutdownNow();

        assertThat(createdCount).isEqualTo(5);
        assertThat(notEnoughCount).isEqualTo(11);

        int remainingSeats = showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats();
        Integer soldSeats = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtime.getId());
        Integer missingRefCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND (payment_ref IS NULL OR payment_ref = '')",
                Integer.class, showtime.getId());

        assertThat(remainingSeats).isEqualTo(0);
        assertThat(remainingSeats + soldSeats).isEqualTo(initialSeats);
        assertThat(missingRefCount).isEqualTo(0);
    }

    @Test
    void datVeDongThoiLanRequestThanhToanLoiVanDungDuLieuVaMaTraVe() throws Exception {
        int initialSeats = 10;
        Showtime showtime = createTestShowtime(250_000L, initialSeats);

        // 5 request hợp lệ (2 vé = 500k <= 1M) + 5 request lỗi thanh toán (5 vé = 1.25M > 1M) + 2 request hợp lệ dư (2 vé = 500k)
        List<Integer> quantities = List.of(5, 2, 5, 2, 5, 2, 5, 2, 5, 2, 2, 2);
        ExecutorService pool = Executors.newFixedThreadPool(quantities.size());
        CountDownLatch ready = new CountDownLatch(quantities.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Map.Entry<Integer, ResponseEntity<String>>>> futures = new ArrayList<>();

        for (int qty : quantities) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                ResponseEntity<String> res = restTemplate.postForEntity(
                        "/api/bookings",
                        new CreateBookingRequest(2L, showtime.getId(), qty),
                        String.class);
                return Map.entry(qty, res);
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int createdCount = 0;
        int paymentFailedCount = 0;
        int notEnoughCount = 0;
        for (Future<Map.Entry<Integer, ResponseEntity<String>>> f : futures) {
            Map.Entry<Integer, ResponseEntity<String>> entry = f.get(20, TimeUnit.SECONDS);
            int qty = entry.getKey();
            ResponseEntity<String> res = entry.getValue();

            if (res.getStatusCode() == HttpStatus.CREATED) {
                assertThat(qty).isEqualTo(2);
                createdCount++;
            } else if (res.getStatusCode() == HttpStatus.PAYMENT_REQUIRED) {
                assertThat(qty).isEqualTo(5);
                assertThat(res.getBody()).contains("PAYMENT_FAILED");
                paymentFailedCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                assertThat(res.getBody()).contains("NOT_ENOUGH_SEATS");
                notEnoughCount++;
            } else {
                throw new AssertionError("Mã trạng thái không mong đợi: " + res.getStatusCode() + " - " + res.getBody());
            }
        }
        pool.shutdownNow();

        // Toàn bộ 10 ghế phải được đặt hết bởi 5 request hợp lệ (không bị mất ghế do request thanh toán lỗi)
        assertThat(createdCount).isEqualTo(5);
        assertThat(paymentFailedCount + notEnoughCount).isEqualTo(7);

        int remainingSeats = showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats();
        Integer soldSeats = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtime.getId());
        Integer missingRefCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND (payment_ref IS NULL OR payment_ref = '')",
                Integer.class, showtime.getId());

        assertThat(remainingSeats).isEqualTo(0);
        assertThat(remainingSeats + soldSeats).isEqualTo(initialSeats);
        assertThat(missingRefCount).isEqualTo(0);
    }

    @Test
    void huyVeDongThoiChiThanhCongMotLan() throws Exception {
        Showtime showtime = createTestShowtime(90_000L, 10);
        ResponseEntity<BookingResponse> created = restTemplate.postForEntity(
                "/api/bookings",
                new CreateBookingRequest(2L, showtime.getId(), 4),
                BookingResponse.class);
        Long bookingId = created.getBody().id();

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                return restTemplate.postForEntity(
                        "/api/bookings/" + bookingId + "/cancel",
                        new HttpEntity<>(null, headers),
                        String.class);
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        int okCount = 0;
        int invalidStateCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            if (res.getStatusCode() == HttpStatus.OK) {
                okCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                assertThat(res.getBody()).contains("INVALID_STATE");
                invalidStateCount++;
            } else {
                throw new AssertionError("Mã trạng thái không mong đợi: " + res.getStatusCode() + " - " + res.getBody());
            }
        }
        pool.shutdownNow();

        assertThat(okCount).isEqualTo(1);
        assertThat(invalidStateCount).isEqualTo(threads - 1);
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        Booking booking = bookingRepository.findById(bookingId).orElseThrow();
        assertThat(booking.getStatus()).isEqualTo("CANCELLED");
    }
}
