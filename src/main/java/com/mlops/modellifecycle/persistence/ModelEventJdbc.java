package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.ActivityEntry;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class ModelEventJdbc {
    private final JdbcTemplate jdbc;

    public ModelEventJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void add(ModelId model, String type, ModelStatus from, ModelStatus to, String actor,
                    Double accuracy, String note) {
        jdbc.update("""
                        INSERT INTO model_event (model_id, event_type, from_status, to_status, actor, accuracy, note)
                        VALUES (?, ?, ?, ?, ?, ?::double precision, ?)
                        """,
                model.getValue(), type, from == null ? null : from.name(), to.name(), actor, accuracy, note);
    }

    /** Oldest first, so the list reads as a story. */
    public List<ModelEvent> findByModel(ModelId model) {
        return jdbc.query("""
                        SELECT event_type, from_status, to_status, actor, accuracy, note, created_at
                          FROM model_event
                         WHERE model_id = ?
                         ORDER BY created_at, id
                        """,
                (rs, rowNum) -> {
                    double accuracy = rs.getDouble("accuracy");
                    Double accuracyOrNull = rs.wasNull() ? null : accuracy;
                    String from = rs.getString("from_status");
                    return new ModelEvent(
                            rs.getString("event_type"),
                            from == null ? null : ModelJdbc.toStatus(from),
                            ModelJdbc.toStatus(rs.getString("to_status")),
                            rs.getString("actor"),
                            accuracyOrNull,
                            rs.getString("note"),
                            rs.getTimestamp("created_at").toInstant());
                },
                model.getValue());
    }

    /** The newest steps of every model, newest first. */
    public List<ActivityEntry> findRecent(int limit) {
        return jdbc.query("""
                        SELECT e.event_type, e.from_status, e.to_status, e.actor, e.accuracy, e.note, e.created_at,
                               m.id AS model_id, m.name AS model_name, m.business_key, m.model_version
                          FROM model_event e
                          JOIN ml_model m ON m.id = e.model_id
                         ORDER BY e.created_at DESC, e.id DESC
                         LIMIT ?
                        """,
                (rs, rowNum) -> {
                    double accuracy = rs.getDouble("accuracy");
                    Double accuracyOrNull = rs.wasNull() ? null : accuracy;
                    String from = rs.getString("from_status");
                    return new ActivityEntry(
                            rs.getString("event_type"),
                            from == null ? null : ModelJdbc.toStatus(from),
                            ModelJdbc.toStatus(rs.getString("to_status")),
                            rs.getString("actor"),
                            accuracyOrNull,
                            rs.getString("note"),
                            rs.getTimestamp("created_at").toInstant(),
                            rs.getObject("model_id", UUID.class),
                            rs.getString("model_name"),
                            rs.getString("business_key"),
                            rs.getString("model_version"));
                },
                limit);
    }
}
