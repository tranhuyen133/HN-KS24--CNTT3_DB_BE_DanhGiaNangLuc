package vn.rikkei.cinemabox.common;

/** Tham số sai phạm vi (page, size, memberLevel...) -> 400 BAD_REQUEST. */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}