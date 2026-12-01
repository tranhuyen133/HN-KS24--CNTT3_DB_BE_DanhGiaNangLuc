package vn.rikkei.cinemabox.showtime;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    /** Lọc theo phim và sắp xếp startTime tăng dần ngay trong cơ sở dữ liệu. */
    List<Showtime> findByMovieIdOrderByStartTimeAsc(Long movieId);

    /** Khoá dòng suất chiếu (SELECT ... FOR UPDATE) để chống bán vượt khi nhiều luồng đặt cùng lúc. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Showtime s WHERE s.id = :id")
    Optional<Showtime> findByIdForUpdate(@Param("id") Long id);
}
