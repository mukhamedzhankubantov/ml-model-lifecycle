package com.mlops.modellifecycle.persistence;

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

    public boolean roleExists(String role) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role = ?", Integer.class, role);
        return n != null && n > 0;
    }
}
