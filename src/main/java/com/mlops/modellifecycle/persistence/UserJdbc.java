package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.UserSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class UserJdbc {
    private final JdbcTemplate jdbc;

    public UserJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(String username, String passwordHash, String role) {
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, role)
                VALUES (?, ?, ?)
                """, username, passwordHash, role);
    }

    public Optional<AppUser> findByUsername(String username) {
        List<AppUser> rows = jdbc.query(
                "SELECT username, password_hash, role FROM app_user WHERE lower(username) = lower(?)",
                (rs, rowNum) -> new AppUser(
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getString("role")),
                username);
        return rows.stream().findFirst();
    }

    /** Every account with the number of models it owns and the steps it took, the admin first. */
    public List<UserSummary> summaries() {
        return jdbc.query("""
                SELECT u.username, u.role, u.created_at,
                       (SELECT count(*) FROM ml_model m WHERE lower(m.owner) = lower(u.username)) AS models,
                       (SELECT count(*) FROM model_event e WHERE lower(e.actor) = lower(u.username)) AS steps,
                       (SELECT max(e.created_at) FROM model_event e WHERE lower(e.actor) = lower(u.username)) AS last_active
                FROM app_user u
                ORDER BY (u.role = 'ADMIN') DESC, u.created_at, u.id
                """,
                (rs, rowNum) -> new UserSummary(
                        rs.getString("username"),
                        rs.getString("role"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getInt("models"),
                        rs.getInt("steps"),
                        rs.getTimestamp("last_active") == null ? null : rs.getTimestamp("last_active").toInstant()));
    }

    public boolean roleExists(String role) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role = ?", Integer.class, role);
        return n != null && n > 0;
    }
}
