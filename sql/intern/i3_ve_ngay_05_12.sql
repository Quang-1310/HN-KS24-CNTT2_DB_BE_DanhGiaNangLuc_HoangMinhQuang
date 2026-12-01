-- I3. Vé đã xác nhận của các suất ngày 05/12/2026 (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select b.id as booking_id, c.full_name, m.title, s.start_time, b.quantity
from bookings b
         join showtimes s on s.id = b.showtime_id
         join movies m on m.id = s.movie_id
         join customers c on c.id = b.customer_id
where s.start_time = '2026-12-05 00:00:00' and b.status = 'CONFIRMED'
order by s.start_time asc, booking_id asc;