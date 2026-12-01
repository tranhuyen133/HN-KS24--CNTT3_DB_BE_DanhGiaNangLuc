package vn.rikkei.cinemabox.common;

/** Hết ghế hoặc không đủ ghế trống -> 409 NOT_ENOUGH_SEATS. */
public class NotEnoughSeatsException extends RuntimeException {
    public NotEnoughSeatsException(String message) {
        super(message);
    }
}
