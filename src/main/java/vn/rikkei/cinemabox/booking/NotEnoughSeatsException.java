package vn.rikkei.cinemabox.booking;

/** Ném ra khi suất chiếu không còn đủ ghế cho số lượng đặt. */
public class NotEnoughSeatsException extends RuntimeException {

    public NotEnoughSeatsException(String message) {
        super(message);
    }
}

