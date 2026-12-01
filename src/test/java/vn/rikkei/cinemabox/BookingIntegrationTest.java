package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private BookingRepository bookingRepository;

    private Customer taoKhach(String memberLevel) {
        Customer c = new Customer();
        c.setFullName("Khách Test");
        c.setEmail("test-" + UUID.randomUUID() + "@example.com");
        c.setPhone("0901234567");
        c.setMemberLevel(memberLevel);
        return customerRepository.saveAndFlush(c);
    }

    private Showtime taoSuatChieu(long price, int availableSeats) {
        Movie m = new Movie();
        m.setTitle("Phim Test " + UUID.randomUUID());
        m.setGenre("ACTION");
        m.setDurationMin(120);
        m.setAgeRating("T13");
        m.setReleaseDate(LocalDate.of(2026, 12, 1));
        m = movieRepository.saveAndFlush(m);

        Room r = new Room();
        r.setName("Phòng Test " + UUID.randomUUID().toString().substring(0, 8));
        r.setTotalSeats(100);
        r = roomRepository.saveAndFlush(r);

        Showtime s = new Showtime();
        s.setMovie(m);
        s.setRoom(r);
        s.setStartTime(LocalDateTime.of(2026, 12, 10, 19, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    private int tongVeConfirmedCuaSuat(Long showtimeId) {
        return bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtimeId) && "CONFIRMED".equals(b.getStatus()))
                .mapToInt(Booking::getQuantity)
                .sum();
    }

    @Test
    void thanhToanBiTuChoi_tra402_giuNguyenGheVaKhongCoBookingConfirmed() throws Exception {
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(300_000L, 10);

        String body = """
                {"customerId": %d, "showtimeId": %d, "quantity": 4}
                """.formatted(khach.getId(), suat.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Showtime sauKhiDat = showtimeRepository.findById(suat.getId()).orElseThrow();
        assertEquals(10, sauKhiDat.getAvailableSeats());
        assertEquals(0, tongVeConfirmedCuaSuat(suat.getId()));
    }

    @Test
    void khongDuGhe_tra409_duLieuKhongDoi() throws Exception {
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(100_000L, 2);

        String body = """
                {"customerId": %d, "showtimeId": %d, "quantity": 3}
                """.formatted(khach.getId(), suat.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        Showtime sauKhiDat = showtimeRepository.findById(suat.getId()).orElseThrow();
        assertEquals(2, sauKhiDat.getAvailableSeats());
        assertEquals(0, tongVeConfirmedCuaSuat(suat.getId()));
    }

    @Test
    void quantityKhongHopLe_tra400ValidationFailed() throws Exception {
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(100_000L, 10);

        for (int q : List.of(0, 6)) {
            String body = """
                    {"customerId": %d, "showtimeId": %d, "quantity": %d}
                    """.formatted(khach.getId(), suat.getId(), q);

            mvc.perform(post("/api/bookings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.details[0].field").value("quantity"));
        }
    }

    @Test
    void datVeKhachGold_giam5PhanTramLamTronXuong() throws Exception {
        Customer khachGold = taoKhach("GOLD");
        // 99_999 * 2 = 199_998; 199_998 * 95 / 100 = 189_998 (làm tròn xuống)
        Showtime suat = taoSuatChieu(99_999L, 10);

        String body = """
                {"customerId": %d, "showtimeId": %d, "quantity": 2}
                """.formatted(khachGold.getId(), suat.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(khachGold.getId()))
                .andExpect(jsonPath("$.showtimeId").value(suat.getId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(189_998))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Showtime sauKhiDat = showtimeRepository.findById(suat.getId()).orElseThrow();
        assertEquals(8, sauKhiDat.getAvailableSeats());
    }

    @Test
    void datVeDongThoi_khongBanVuotVaBaoToanSoGhe() throws Exception {
        int soGheBanDau = 10;
        int soLuong = 15;
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(100_000L, soGheBanDau);

        ExecutorService pool = Executors.newFixedThreadPool(soLuong);
        CountDownLatch sanSang = new CountDownLatch(soLuong);
        CountDownLatch batDau = new CountDownLatch(1);
        List<Future<Integer>> ketQua = new ArrayList<>();

        String body = """
                {"customerId": %d, "showtimeId": %d, "quantity": 1}
                """.formatted(khach.getId(), suat.getId());

        for (int i = 0; i < soLuong; i++) {
            Callable<Integer> task = () -> {
                sanSang.countDown();
                batDau.await();
                MvcResult res = mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn();
                return res.getResponse().getStatus();
            };
            ketQua.add(pool.submit(task));
        }

        sanSang.await();
        batDau.countDown();

        int thanhCong = 0;
        int hetGhe = 0;
        for (Future<Integer> f : ketQua) {
            int st = f.get();
            if (st == 201) {
                thanhCong++;
            } else if (st == 409) {
                hetGhe++;
            } else {
                throw new AssertionError("Status bất ngờ: " + st);
            }
        }
        pool.shutdown();

        Showtime sauKhiDat = showtimeRepository.findById(suat.getId()).orElseThrow();
        int tongConfirmed = tongVeConfirmedCuaSuat(suat.getId());

        assertEquals(soGheBanDau, thanhCong);
        assertEquals(soLuong - soGheBanDau, hetGhe);
        assertTrue(sauKhiDat.getAvailableSeats() >= 0);
        assertEquals(soGheBanDau, sauKhiDat.getAvailableSeats() + tongConfirmed);
    }

    @Test
    void datVeDongThoiLanThanhToanLoi_khongTuChoiNham() throws Exception {
        int soGheBanDau = 5;
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(300_000L, soGheBanDau);

        int soLuongHopLe = 5; // mỗi luồng đặt 1 vé (300k <= 1M) -> phải thành công cả 5
        int soLuongLoi = 3;   // mỗi luồng đặt 4 vé (1.2M > 1M) -> phải ra 402 cả 3
        int tongLuong = soLuongHopLe + soLuongLoi;

        ExecutorService pool = Executors.newFixedThreadPool(tongLuong);
        CountDownLatch sanSang = new CountDownLatch(tongLuong);
        CountDownLatch batDau = new CountDownLatch(1);
        List<Future<Integer>> futuresHopLe = new ArrayList<>();
        List<Future<Integer>> futuresLoi = new ArrayList<>();

        String bodyHopLe = """
                {"customerId": %d, "showtimeId": %d, "quantity": 1}
                """.formatted(khach.getId(), suat.getId());
        String bodyLoi = """
                {"customerId": %d, "showtimeId": %d, "quantity": 4}
                """.formatted(khach.getId(), suat.getId());

        for (int i = 0; i < soLuongLoi; i++) {
            futuresLoi.add(pool.submit(() -> {
                sanSang.countDown();
                batDau.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bodyLoi))
                        .andReturn().getResponse().getStatus();
            }));
        }
        for (int i = 0; i < soLuongHopLe; i++) {
            futuresHopLe.add(pool.submit(() -> {
                sanSang.countDown();
                batDau.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(bodyHopLe))
                        .andReturn().getResponse().getStatus();
            }));
        }

        sanSang.await();
        batDau.countDown();

        for (Future<Integer> f : futuresHopLe) {
            assertEquals(201, f.get());
        }
        for (Future<Integer> f : futuresLoi) {
            int st = f.get();
            assertTrue(st == 402 || st == 409, "Expected 402 or 409 for failing request, got " + st);
        }
        pool.shutdown();

        Showtime sauKhiDat = showtimeRepository.findById(suat.getId()).orElseThrow();
        assertEquals(0, sauKhiDat.getAvailableSeats());
        assertEquals(soGheBanDau, sauKhiDat.getAvailableSeats() + tongVeConfirmedCuaSuat(suat.getId()));
    }

    @Test
    void huyVeConfirmed_traGhe_vaHuyLanHaiTra409() throws Exception {
        Customer khach = taoKhach("STANDARD");
        Showtime suat = taoSuatChieu(100_000L, 6);

        String body = """
                {"customerId": %d, "showtimeId": %d, "quantity": 2}
                """.formatted(khach.getId(), suat.getId());

        MvcResult created = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(created.getResponse().getContentAsString());
        long bookingId = json.get("id").asLong();

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        Showtime sauKhiHuy = showtimeRepository.findById(suat.getId()).orElseThrow();
        assertEquals(6, sauKhiHuy.getAvailableSeats());

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));
    }
}
