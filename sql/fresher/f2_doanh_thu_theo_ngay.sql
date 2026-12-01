-- F2. Doanh thu theo ngày chiếu (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
select
    DATE(s.start_time) as ngay,
    count(b.id) as so_luot_dat,
    COALESCE(sum(b.total_amount), 0) as doanh_thu
from showtimes s
left join bookings b on b.showtime_id = s.id and b.status = 'CONFIRMED'
group by DATE(s.start_time)
order by ngay asc;