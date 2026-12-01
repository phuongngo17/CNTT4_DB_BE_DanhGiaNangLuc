-- F2. Số phim và số vé theo thể loại (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT m.title,
       COALESCE(SUM(b.quantity), 0) AS so_ve,
       COALESCE(SUM(b.total_amount), 0) AS genre
FROM movies m
         LEFT JOIN showtimes s ON s.movie_id = m.id
         LEFT JOIN bookings b ON b.showtime_id = s.id AND b.status = 'CONFIRMED'
GROUP BY m.id, m.title
ORDER BY so_ve DESC, genre ASC;
