-- F1. Lệnh CREATE TABLE employees (xem đề). Chỉ tạo bảng employees, không sửa bảng có sẵn.
CREATE TABLE employees (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name   VARCHAR(100) NOT NULL,
    enmail      VARCHAR(150) NOT NULL UNIQUE,
    role        ENUM(CASHIER, MANAGER, TECHNICIAN),
    room_id     VARCHAR(500),
    salary      BIGINT NOT NULL ,
    hired_at    DATE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_room FOREIGN KEY (room_id) REFERENCES room (id);
);