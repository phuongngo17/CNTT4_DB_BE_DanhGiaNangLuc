package vn.rikkei.cinemabox.showtime;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

public record RoomResponse(
        Long id,
        String movieTitle,
        String roomName,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
        LocalDateTime startTime,
        Long price,
        Integer availableSeats) {

    public static RoomResponse from(Showtime s) {
        return new RoomResponse(
                s.getId(),
                s.getMovie() != null ? s.getMovie().getTitle() : null,
                s.getRoom() != null ? s.getRoom().getName() : null,
                s.getStartTime(),
                s.getPrice(),
                s.getAvailableSeats()
        );
    }
}
