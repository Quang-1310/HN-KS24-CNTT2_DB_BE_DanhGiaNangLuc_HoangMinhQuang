package vn.rikkei.cinemabox.movie;

import vn.rikkei.cinemabox.showtime.Showtime;

import java.time.LocalDateTime;

public record ShowtimeResponse(
        Long id,
        String roomName,
        LocalDateTime startTime,
        Long price,
        Integer availableSeats
) {
    public static ShowtimeResponse from(Showtime showtime){
        return new ShowtimeResponse(
                showtime.getId(),
                showtime.getRoom().getName(),
                showtime.getStartTime(),
                showtime.getPrice(),
                showtime.getAvailableSeats()
        );
    }
}
