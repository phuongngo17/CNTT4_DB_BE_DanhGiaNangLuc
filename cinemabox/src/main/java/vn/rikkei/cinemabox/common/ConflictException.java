package vn.rikkei.cinemabox.common;

/** Ném ra khi trùng dữ liệu duy nhất như email (409 CONFLICT). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
