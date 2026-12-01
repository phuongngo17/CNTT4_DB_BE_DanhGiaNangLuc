package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SqlQueriesTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUpEmployeesTable() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS employees");
    }

    private String readSql(String relativePath) throws Exception {
        return Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
    }

    @Test
    void i1PhimKhoiChieuThang11() throws Exception {
        String sql = readSql("sql/intern/i1_phim_thang_11.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("TITLE", "GENRE", "RELEASE_DATE");
        assertThat(rows).extracting(r -> r.get("TITLE"))
                .containsExactly("Chú Mèo Phi Hành Gia", "Biệt Đội Sấm Sét", "Ngôi Nhà Trong Sương");
    }

    @Test
    void i2SuatChieuBuoiToiConGhe() throws Exception {
        String sql = readSql("sql/intern/i2_suat_buoi_toi.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertThat(rows).hasSize(6);
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("TITLE", "ROOM_NAME", "START_TIME", "AVAILABLE_SEATS");
        assertThat(rows).allSatisfy(r -> assertThat(((Number) r.get("AVAILABLE_SEATS")).intValue()).isGreaterThanOrEqualTo(1));
        assertThat(rows.get(0).get("TITLE")).isEqualTo("Biệt Đội Sấm Sét");
        assertThat(rows.get(0).get("ROOM_NAME")).isEqualTo("Phòng IMAX");
    }

    @Test
    void i3VeDaXacNhanCuaKhachGold() throws Exception {
        String sql = readSql("sql/intern/i3_ve_khach_gold.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertThat(rows).hasSize(6);
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("BOOKING_ID", "FULL_NAME", "TITLE", "TOTAL_AMOUNT");
        assertThat(rows).extracting(r -> ((Number) r.get("TOTAL_AMOUNT")).longValue())
                .containsExactly(540000L, 324000L, 234000L, 216000L, 67500L, 54000L);
    }

    @Test
    void f1CreateTableEmployeesVaRangBuoc() throws Exception {
        String ddl = readSql("sql/fresher/f1_employees.sql");
        jdbcTemplate.execute(ddl);

        // Chèn hợp lệ (không truyền hired_at -> mặc định ngày hiện tại; room_id hợp lệ)
        jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Nguyễn Minh", "minh.nguyen@cinemabox.vn", "MANAGER", 1L, 12000000L);

        // Chèn hợp lệ (room_id NULL, salary đúng biên 4.000.000)
        jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Trần Lan", "lan.tran@cinemabox.vn", "CASHIER", null, 4000000L);

        Date hiredAt = jdbcTemplate.queryForObject(
                "SELECT hired_at FROM employees WHERE email = ?", Date.class, "minh.nguyen@cinemabox.vn");
        assertThat(hiredAt).isNotNull();
        assertThat(hiredAt.toLocalDate()).isEqualTo(LocalDate.now());

        // Chặn email trùng
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Người Khác", "minh.nguyen@cinemabox.vn", "TECHNICIAN", 1L, 5000000L))
                .isInstanceOf(DataAccessException.class);

        // Chặn role không hợp lệ
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Sai Role", "sai.role@cinemabox.vn", "ADMIN", 1L, 5000000L))
                .isInstanceOf(DataAccessException.class);

        // Chặn salary < 4.000.000
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Lương Thấp", "luong.thap@cinemabox.vn", "CASHIER", 1L, 3999999L))
                .isInstanceOf(DataAccessException.class);

        // Chặn room_id không tồn tại (FK)
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                "Sai Phòng", "sai.phong@cinemabox.vn", "TECHNICIAN", 9999L, 5000000L))
                .isInstanceOf(DataAccessException.class);

        // Chặn full_name NULL
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO employees (full_name, email, role, room_id, salary) VALUES (?, ?, ?, ?, ?)",
                null, "null.name@cinemabox.vn", "CASHIER", null, 5000000L))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void f2SoPhimVaSoVeTheoTheLoai() throws Exception {
        String sql = readSql("sql/fresher/f2_ve_theo_the_loai.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertThat(rows).hasSize(5);
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("GENRE", "SO_PHIM", "SO_VE");

        // Kiểm tra dữ liệu mẫu: ACTION (4 phim, 23 vé), DRAMA (2 phim, 5 vé), ANIMATION (2 phim, 2 vé),
        // HORROR (1 phim, 2 vé), COMEDY (1 phim, 1 vé)
        assertThat(rows).extracting(r -> r.get("GENRE"))
                .containsExactly("ACTION", "DRAMA", "ANIMATION", "HORROR", "COMEDY");
        assertThat(rows).extracting(r -> ((Number) r.get("SO_PHIM")).longValue())
                .containsExactly(4L, 2L, 2L, 1L, 1L);
        assertThat(rows).extracting(r -> ((Number) r.get("SO_VE")).longValue())
                .containsExactly(23L, 5L, 2L, 2L, 1L);
    }

    @Test
    void f3KhachMuaNhieuVe() throws Exception {
        String sql = readSql("sql/fresher/f3_khach_mua_nhieu.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("FULL_NAME", "EMAIL", "TONG_VE");
        assertThat(rows).extracting(r -> r.get("EMAIL"))
                .containsExactly("binh.tran@example.com", "duc.hoang@example.com", "ha.vu@example.com");
        assertThat(rows).extracting(r -> ((Number) r.get("TONG_VE")).longValue())
                .containsExactly(8L, 6L, 6L);
    }

    @Test
    void rangBuocSchemaChanAvailableSeatsAm() {
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = 1"))
                .isInstanceOf(DataAccessException.class);
    }
}
