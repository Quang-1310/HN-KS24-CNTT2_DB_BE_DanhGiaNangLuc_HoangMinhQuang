-- F1. Lệnh CREATE TABLE refunds (xem đề). Chỉ tạo bảng refunds, không sửa bảng có sẵn.
CREATE table refunds (
    id bigint auto_increment primary key,
    booking_id bigint not null,
    amount bigint not null check ( amount > 0),
    reason not null varchar(200),
    status NOT NULL DEFAULT PENDING,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    constraint fk_customer foreign key (customer_id) references customers(id),
    constraint fk_movie foreign key (movie_id) references movies(id)
);