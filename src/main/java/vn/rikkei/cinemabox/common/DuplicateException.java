package vn.rikkei.cinemabox.common;

/** Trùng dữ liệu duy nhất (ví dụ email) -> 409 CONFLICT. */
public class DuplicateException extends RuntimeException {
    public DuplicateException(String message) {
        super(message);
    }
}