package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.CatalogItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@Repository
public class CatalogJdbc {
    static final int LIST_LIMIT = 1000;

    private final JdbcTemplate jdbc;

    public CatalogJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Most downloaded first; the table is a small snapshot, the cap is only a safety net. */
    public List<CatalogItem> findAll() {
        return jdbc.query("""
                        SELECT hf_id, author, name, task, library, license, downloads, likes, parameters,
                               gated, tags, created_at, last_modified
                          FROM catalog_model
                         ORDER BY downloads DESC, hf_id
                         LIMIT\s""" + LIST_LIMIT,
                (rs, rowNum) -> {
                    long parameters = rs.getLong("parameters");
                    Long parametersOrNull = rs.wasNull() ? null : parameters;
                    String tags = rs.getString("tags");
                    return new CatalogItem(
                            rs.getString("hf_id"),
                            rs.getString("author"),
                            rs.getString("name"),
                            rs.getString("task"),
                            rs.getString("library"),
                            rs.getString("license"),
                            rs.getLong("downloads"),
                            rs.getInt("likes"),
                            parametersOrNull,
                            rs.getBoolean("gated"),
                            tags == null || tags.isBlank() ? List.of() : Arrays.asList(tags.split(",")),
                            toInstant(rs.getTimestamp("created_at")),
                            toInstant(rs.getTimestamp("last_modified")));
                });
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
