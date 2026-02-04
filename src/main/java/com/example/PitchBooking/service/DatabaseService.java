package com.example.PitchBooking.service;

import com.example.PitchBooking.model.PitchBooking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import jakarta.annotation.PostConstruct;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

@Service
public class DatabaseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseService.class);

    @Autowired private JdbcTemplate jdbcTemplate;

    @PostConstruct
    public void initDatabase() {
        try {
            LOGGER.info("Initializing Database tables...");
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS bookings (id SERIAL PRIMARY KEY, client_name VARCHAR(255), client_email VARCHAR(255), pitch_type VARCHAR(50), booking_date VARCHAR(20), start_time TIME, end_time TIME, status VARCHAR(50), price DECIMAL)");
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS availability_blocks (id SERIAL PRIMARY KEY, pitch_type VARCHAR(50), block_date VARCHAR(20), reason VARCHAR(255))");
            LOGGER.info("Database tables initialized successfully.");
        } catch (Exception e) {
            LOGGER.error("Failed to initialize database", e);
        }
    }

    private java.sql.Time toSqlTime(String t) {
        if (t == null) return null;
        if (t.length() == 5) t += ":00";
        try { return java.sql.Time.valueOf(t); }
        catch (Exception e) {
            LOGGER.error("Error parsing time string: {}", t, e);
            return null;
        }
    }

    public Integer attemptReservation(PitchBooking b) {
        LOGGER.debug("Attempting reservation for {} on {} {}-{}", b.getPitchType(), b.getDate(), b.getStartTime(), b.getEndTime());

        String checkSql = "SELECT COUNT(*) FROM availability_blocks WHERE pitch_type = ? AND block_date = ?";
        Integer blocks = jdbcTemplate.queryForObject(checkSql, Integer.class, b.getPitchType(), b.getDate());

        if (blocks != null && blocks > 0) {
            LOGGER.warn("Reservation failed: Date {} is blocked by admin.", b.getDate());
            return null;
        }

        String sql = "INSERT INTO bookings (client_name, client_email, pitch_type, booking_date, start_time, end_time, status, price) " +
                "SELECT ?, ?, ?, ?, ?, ?, 'RESERVED', ? WHERE NOT EXISTS (" +
                "SELECT 1 FROM bookings WHERE pitch_type = ? AND booking_date = ? AND status NOT IN ('CANCELLED', 'REJECTED', 'CANCELLED_BY_ADMIN') AND (start_time < ? AND end_time > ?))";

        KeyHolder keyHolder = new GeneratedKeyHolder();
        int rows = jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, b.getClientName()); ps.setString(2, b.getClientEmail());
            ps.setString(3, b.getPitchType()); ps.setString(4, b.getDate());
            ps.setTime(5, toSqlTime(b.getStartTime())); ps.setTime(6, toSqlTime(b.getEndTime()));
            ps.setDouble(7, b.getPrice());
            ps.setString(8, b.getPitchType()); ps.setString(9, b.getDate());
            ps.setTime(10, toSqlTime(b.getEndTime())); ps.setTime(11, toSqlTime(b.getStartTime()));
            return ps;
        }, keyHolder);

        if (rows > 0 && keyHolder.getKey() != null) {
            int id = keyHolder.getKey().intValue();
            LOGGER.info("Reservation successful. Generated Booking ID: {}", id);
            return id;
        } else {
            LOGGER.warn("Reservation failed: Slot overlap detected or insert failed.");
            return null;
        }
    }

    public PitchBooking getBookingById(Integer id) {
        String sql = "SELECT * FROM bookings WHERE id = ?";
        try {
            return jdbcTemplate.queryForObject(sql, (rs, rowNum) -> {
                PitchBooking b = new PitchBooking();
                b.setId(rs.getInt("id"));
                b.setClientName(rs.getString("client_name"));
                b.setClientEmail(rs.getString("client_email"));
                b.setPitchType(rs.getString("pitch_type"));
                b.setDate(rs.getString("booking_date"));
                b.setStartTime(rs.getString("start_time"));
                b.setEndTime(rs.getString("end_time"));
                b.setStatus(rs.getString("status"));
                b.setPrice(rs.getDouble("price"));
                return b;
            }, id);
        } catch (Exception e) {
            LOGGER.error("Booking not found for ID: {}", id);
            return null;
        }
    }

    public boolean checkAndReserveReschedule(String type, String date, String start, String end, Integer id) {
        LOGGER.debug("Checking reschedule availability for Booking ID {} -> {} {}-{}", id, date, start, end);

        String countSql = "SELECT COUNT(*) FROM bookings WHERE pitch_type=? AND booking_date=? AND id!=? AND status NOT IN ('CANCELLED','REJECTED','CANCELLED_BY_ADMIN') AND (start_time < ? AND end_time > ?)";
        Integer count = jdbcTemplate.queryForObject(countSql, Integer.class, type, date, id, toSqlTime(end), toSqlTime(start));

        if (count != null && count == 0) {
            int updated = jdbcTemplate.update("UPDATE bookings SET booking_date=?, start_time=?, end_time=?, status='PENDING_RESCHEDULE' WHERE id=?",
                    date, toSqlTime(start), toSqlTime(end), id);

            LOGGER.info("Reschedule slot reserved (PENDING_RESCHEDULE) for ID {}. Rows updated: {}", id, updated);
            return updated > 0;
        }

        LOGGER.warn("Reschedule failed: Slot conflict detected for ID {}", id);
        return false;
    }

    public void confirmReschedule(Integer id) {
        int rows = jdbcTemplate.update("UPDATE bookings SET status='ACCEPTED' WHERE id=?", id);
        LOGGER.info("Confirmed reschedule for Booking ID {}. Status set to ACCEPTED. Rows: {}", id, rows);
    }

    public void cancelBooking(Integer id) {
        int rows = jdbcTemplate.update("UPDATE bookings SET status='CANCELLED' WHERE id=?", id);
        LOGGER.warn("Cancelled Booking ID {}. Rows updated: {}", id, rows);
    }

    public void updateStatus(Integer id, String status) {
        int rows = jdbcTemplate.update("UPDATE bookings SET status=? WHERE id=?", status, id);
        LOGGER.info("Updated Booking ID {} status to '{}'. Rows: {}", id, status, rows);
    }

    public void addAvailabilityBlock(String type, String date, String reason) {
        jdbcTemplate.update("INSERT INTO availability_blocks (pitch_type, block_date, reason) VALUES (?,?,?)", type, date, reason);
        LOGGER.info("Added availability block: {} on {} ({})", type, date, reason);
    }

    public List<Map<String, Object>> findConflictingBookings(String type, String date) {
        List<Map<String, Object>> list = jdbcTemplate.queryForList("SELECT * FROM bookings WHERE pitch_type=? AND booking_date=? AND status NOT IN ('CANCELLED','REJECTED','CANCELLED_BY_ADMIN')", type, date);
        LOGGER.info("Found {} conflicting bookings for {} on {}", list.size(), type, date);
        return list;
    }

    public void cancelBookingsForDate(String type, String date) {
        int rows = jdbcTemplate.update("UPDATE bookings SET status='CANCELLED_BY_ADMIN' WHERE pitch_type=? AND booking_date=?", type, date);
        LOGGER.warn("Mass cancelled {} bookings for {} on {} due to admin block.", rows, type, date);
    }
}