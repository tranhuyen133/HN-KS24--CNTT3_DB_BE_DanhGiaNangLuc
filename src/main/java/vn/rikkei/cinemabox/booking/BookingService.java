package vn.rikkei.cinemabox.booking;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

/**
 * Nghiệp vụ đặt vé và huỷ vé an toàn đồng thời.
 * Khoá bi quan (PESSIMISTIC_WRITE) trên suất chiếu trong transaction để không bán vượt và không từ chối nhầm
 * khi có giao dịch thanh toán lỗi đồng thời.
 */
@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;

    public BookingService(
            BookingRepository bookingRepository,
            CustomerRepository customerRepository,
            ShowtimeRepository showtimeRepository,
            PaymentGateway paymentGateway) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
    }

    @Transactional
    public BookingResponse create(CreateBookingRequest req) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId()));

        // Khoá hàng suất chiếu trước khi kiểm tra ghế và gọi thanh toán
        Showtime showtime = showtimeRepository.findByIdForUpdate(req.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId()));

        if (showtime.getAvailableSeats() < req.quantity()) {
            throw new NotEnoughSeatsException(
                    "Không đủ ghế trống (còn " + showtime.getAvailableSeats() + ", cần " + req.quantity() + ")");
        }

        // Tính tiền bằng số nguyên long (giảm 5% làm tròn xuống cho GOLD, tránh sai số double)
        long rawTotal = showtime.getPrice() * req.quantity();
        long totalAmount = "GOLD".equals(customer.getMemberLevel())
                ? (rawTotal * 95L) / 100L
                : rawTotal;

        // Nếu PaymentGateway ném PaymentFailedException (RuntimeException), transaction tự rollback toàn bộ
        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        showtime.setAvailableSeats(showtime.getAvailableSeats() - req.quantity());

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(req.quantity());
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);

        return BookingResponse.from(bookingRepository.saveAndFlush(booking));
    }

    @Transactional
    public BookingResponse cancel(Long bookingId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + bookingId));

        if (!"CONFIRMED".equals(booking.getStatus())) {
            throw new InvalidStateException("Chỉ có thể huỷ vé đang ở trạng thái CONFIRMED");
        }

        Showtime showtime = showtimeRepository.findByIdForUpdate(booking.getShowtime().getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy suất chiếu id=" + booking.getShowtime().getId()));

        booking.setStatus("CANCELLED");
        showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());

        return BookingResponse.from(bookingRepository.saveAndFlush(booking));
    }
}
