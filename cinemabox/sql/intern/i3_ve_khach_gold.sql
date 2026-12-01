-- I3. Vé đã xác nhận của khách GOLD (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT b.id AS booking_id, m.title, b.total_amount
FROM bookings b
         JOIN customers c ON b.customer_id = c.id
         JOIN movies m ON s.movie_id = m.id
WHERE c.memberLevel = 'GOLD'
  AND b.status = 'CONFIRMED'
ORDER BY s.start_time ASC;
