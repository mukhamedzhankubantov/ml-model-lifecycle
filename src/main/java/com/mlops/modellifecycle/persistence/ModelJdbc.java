package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelPage;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelSort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.StatusCounts;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ModelJdbc {
    private static final String COLUMNS = """
            id, business_key, status, name, description, algorithm, framework, model_version,
            owner, accuracy, precision_score, recall_score, f1_score, latency_ms, decision_note,
            created_at, updated_at""";

    private static final RowMapper<ModelItem> MAPPER = (rs, rowNum) -> {
        return new ModelItem(
                new ModelId(rs.getObject("id", UUID.class)),
                new ModelKey(rs.getString("business_key")),
                toStatus(rs.getString("status")),
                rs.getString("name"),
                new ModelDetails(
                        rs.getString("description"),
                        rs.getString("algorithm"),
                        rs.getString("framework"),
                        rs.getString("model_version"),
                        new ModelMetrics(
                                number(rs, "precision_score"),
                                number(rs, "recall_score"),
                                number(rs, "f1_score"),
                                number(rs, "latency_ms"))),
                rs.getString("owner"),
                number(rs, "accuracy"),
                rs.getString("decision_note"),
                toInstant(rs.getTimestamp("created_at")),
                toInstant(rs.getTimestamp("updated_at")));
    };

    private final JdbcTemplate jdbc;

    public ModelJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(ModelId id, ModelKey key, ModelStatus status, String name) {
        insert(id, key, status, name, ModelDetails.none(), null);
    }

    public void insert(ModelId id, ModelKey key, ModelStatus status, String name,
                       ModelDetails details, String owner) {
        ModelMetrics m = details.metrics();
        jdbc.update("""
                INSERT INTO ml_model (id, business_key, status, name, description, algorithm, framework,
                                      model_version, owner, precision_score, recall_score, f1_score, latency_ms)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::double precision, ?::double precision,
                        ?::double precision, ?::double precision)
                """, id.getValue(), key.getValue(), status.name(), name,
                details.description(), details.algorithm(), details.framework(), details.version(), owner,
                m.precision(), m.recall(), m.f1(), m.latencyMs());
    }

    /** Stores the measured values that are given and keeps the ones that are not. */
    public void updateMetrics(ModelId id, ModelMetrics m) {
        if (m == null || m.isEmpty()) {
            return;
        }
        jdbc.update("""
                UPDATE ml_model
                   SET precision_score = COALESCE(?::double precision, precision_score),
                       recall_score    = COALESCE(?::double precision, recall_score),
                       f1_score        = COALESCE(?::double precision, f1_score),
                       latency_ms      = COALESCE(?::double precision, latency_ms),
                       updated_at      = now()
                 WHERE id = ?
                """, m.precision(), m.recall(), m.f1(), m.latencyMs(), id.getValue());
    }

    /**
     * Replaces the name and the details of a DRAFT model. What is left out is cleared, so a measured value
     * can be taken back. False when the model is gone or is no longer a DRAFT.
     */
    public boolean updateDraft(ModelId id, String name, ModelDetails details) {
        ModelMetrics m = details.metrics();
        return jdbc.update("""
                        UPDATE ml_model
                           SET name = ?, description = ?, algorithm = ?, framework = ?, model_version = ?,
                               precision_score = ?::double precision, recall_score = ?::double precision,
                               f1_score = ?::double precision, latency_ms = ?::double precision,
                               updated_at = now()
                         WHERE id = ? AND status = ?
                        """,
                name, details.description(), details.algorithm(), details.framework(), details.version(),
                m.precision(), m.recall(), m.f1(), m.latencyMs(),
                id.getValue(), ModelStatus.DRAFT.name()) == 1;
    }

    /** Deletes a DRAFT model (its history goes with it); false when it is gone or is no longer a DRAFT. */
    public boolean deleteDraft(ModelId id) {
        return jdbc.update("DELETE FROM ml_model WHERE id = ? AND status = ?",
                id.getValue(), ModelStatus.DRAFT.name()) == 1;
    }

    /** EVALUATED -> REJECTED with the reason; false when the model is no longer in {@code from}. */
    public boolean reject(ModelId id, ModelStatus from, String reason) {
        return jdbc.update("""
                        UPDATE ml_model
                           SET status = ?, decision_note = ?, updated_at = now()
                         WHERE id = ? AND status = ?
                        """,
                ModelStatus.REJECTED.name(), reason, id.getValue(), from.name()) == 1;
    }

    public int count(ModelKey key) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM ml_model WHERE business_key = ?",
                Integer.class,
                key.getValue());
        return n == null ? 0 : n;
    }

    public Optional<ModelStatus> findStatus(ModelKey key) {
        List<String> rows = jdbc.queryForList(
                "SELECT status FROM ml_model WHERE business_key = ?",
                String.class,
                key.getValue());
        return rows.stream().findFirst().map(ModelJdbc::toStatus);
    }

    public Optional<ModelItem> findById(ModelId id) {
        List<ModelItem> rows = jdbc.query(
                "SELECT " + COLUMNS + " FROM ml_model WHERE id = ?", MAPPER, id.getValue());
        return rows.stream().findFirst();
    }

    /**
     * One page of the models that match, in the order asked for. The row id breaks every tie, so a model
     * is never shown twice or skipped while someone turns the pages. The caller keeps {@code size} sensible.
     */
    public ModelPage findPage(ModelQuery query, int page, int size) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);

        Long total = jdbc.queryForObject("SELECT count(*) FROM ml_model" + where, Long.class, args.toArray());

        args.add(size);
        args.add((long) Math.max(0, page) * size);
        List<ModelItem> items = jdbc.query(
                "SELECT " + COLUMNS + " FROM ml_model" + where + " ORDER BY " + order(query.sort())
                        + " LIMIT ? OFFSET ?",
                MAPPER, args.toArray());
        return new ModelPage(items, total == null ? 0 : total);
    }

    /** How many models are in each status; with an owner, only that person's models. */
    public StatusCounts counts(String owner) {
        List<Object> args = new ArrayList<>();
        String where = "";
        if (owner != null) {
            where = " WHERE lower(owner) = lower(?)";
            args.add(owner);
        }
        long draft = 0, evaluated = 0, production = 0, rejected = 0;
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT status, count(*) AS n FROM ml_model" + where + " GROUP BY status", args.toArray())) {
            long n = ((Number) row.get("n")).longValue();
            switch (toStatus((String) row.get("status"))) {
                case DRAFT -> draft = n;
                case EVALUATED -> evaluated = n;
                case PRODUCTION -> production = n;
                case REJECTED -> rejected = n;
            }
        }
        return new StatusCounts(draft, evaluated, production, rejected);
    }

    private static String where(ModelQuery query, List<Object> args) {
        StringBuilder sql = new StringBuilder(" WHERE true");
        if (query.status() != null) {
            sql.append(" AND status = ?");
            args.add(query.status().name());
        }
        if (query.owner() != null) {
            sql.append(" AND lower(owner) = lower(?)");
            args.add(query.owner());
        }
        if (query.text() != null) {
            String like = "%" + escapeLike(query.text()) + "%";
            sql.append(" AND (name ILIKE ? OR business_key ILIKE ? OR owner ILIKE ?"
                    + " OR algorithm ILIKE ? OR framework ILIKE ? OR description ILIKE ?)");
            for (int i = 0; i < 6; i++) {
                args.add(like);
            }
        }
        return sql.toString();
    }

    /** The user's text is data: % and _ must match themselves, not act as wildcards. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String order(ModelSort sort) {
        return switch (sort) {
            case NEWEST -> "created_at DESC, id";
            case UPDATED -> "updated_at DESC, id";
            case WAITING -> "updated_at, id";
            case NAME -> "lower(name), id";
            case ACCURACY -> "accuracy DESC NULLS LAST, id";
        };
    }

    public boolean updateStatus(ModelId id, ModelStatus from, ModelStatus to) {
        return updateStatus(id, from, to, null);
    }

    /** Moves the model only if it is still in {@code from}; a non-null accuracy is stored with the move. */
    public boolean updateStatus(ModelId id, ModelStatus from, ModelStatus to, Double accuracy) {
        return jdbc.update("""
                        UPDATE ml_model
                           SET status = ?, accuracy = COALESCE(?::double precision, accuracy), updated_at = now()
                         WHERE id = ? AND status = ?
                        """,
                to.name(), accuracy, id.getValue(), from.name()) == 1;
    }

    static ModelStatus toStatus(String text) {
        try {
            return ModelStatus.valueOf(text);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalStateException("unknown status in database: " + text, ex);
        }
    }

    private static Double number(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
