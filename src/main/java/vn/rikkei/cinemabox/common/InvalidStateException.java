package vn.rikkei.cinemabox.common;

/** Trạng thái hiện tại không cho phép thao tác (ví dụ huỷ vé đã huỷ) -> 409 INVALID_STATE. */
public class InvalidStateException extends RuntimeException {
    public InvalidStateException(String message) {
        super(message);
    }
}
