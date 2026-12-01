package vn.rikkei.cinemabox.movie;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
@Transactional(readOnly = true)
public class ShowTimeService {
    private final ShowtimeRepository showtimeRepository;

    public ShowTimeService(ShowtimeRepository showtimeRepository){
        this.showtimeRepository = showtimeRepository;
    }

    public ShowtimeResponse getShowTimeById(Long id){
        Showtime showtime = showtimeRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy xuất chiếu"));
        return ShowtimeResponse.from(showtime);
    }
}
