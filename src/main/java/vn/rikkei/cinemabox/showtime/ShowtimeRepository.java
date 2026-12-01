package vn.rikkei.cinemabox.showtime;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    /** Lọc theo phim và sắp xếp startTime tăng dần ngay trong cơ sở dữ liệu. */
    List<Showtime> findByMovieIdOrderByStartTimeAsc(Long movieId);
}