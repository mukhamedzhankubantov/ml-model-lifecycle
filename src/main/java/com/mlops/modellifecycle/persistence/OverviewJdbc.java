package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.Overview;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The grouped numbers of the Overview page. Each one is a single query over all models. */
@Repository
public class OverviewJdbc {
    private final JdbcTemplate jdbc;

    public OverviewJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The mean accuracy of the models in production that have one; null when there is none. */
    public Double averageProductionAccuracy() {
        return jdbc.queryForObject(
                "SELECT avg(accuracy) FROM ml_model WHERE status = 'PRODUCTION' AND accuracy IS NOT NULL",
                Double.class);
    }

    public List<Overview.Count> frameworks(int limit) {
        return topBy("framework", limit);
    }

    public List<Overview.Count> algorithms(int limit) {
        return topBy("algorithm", limit);
    }

    // The column is one of the two names above, never text from a request.
    private List<Overview.Count> topBy(String column, int limit) {
        return jdbc.query("SELECT coalesce(nullif(trim(" + column + "), ''), 'Not set') AS label, count(*) AS n"
                        + " FROM ml_model GROUP BY 1 ORDER BY n DESC, label LIMIT ?",
                (rs, rowNum) -> new Overview.Count(rs.getString("label"), rs.getLong("n")), limit);
    }

    public List<Overview.Ranked> bestByF1(int limit) {
        return jdbc.query("SELECT id, name, model_version, f1_score AS value FROM ml_model"
                        + " WHERE f1_score IS NOT NULL ORDER BY f1_score DESC, id LIMIT ?",
                OverviewJdbc::ranked, limit);
    }

    public List<Overview.Ranked> productionByAccuracy(int limit) {
        return jdbc.query("SELECT id, name, model_version, accuracy AS value FROM ml_model"
                        + " WHERE status = 'PRODUCTION' AND accuracy IS NOT NULL ORDER BY accuracy DESC, id LIMIT ?",
                OverviewJdbc::ranked, limit);
    }

    /**
     * History steps per day for the last {@code days} days. A day is a day of the viewer, so the
     * viewer's offset from UTC in minutes is added before the date is cut. Quiet days are not returned.
     */
    public List<Overview.Day> stepsPerDay(int days, int offsetMinutes) {
        return jdbc.query("""
                        SELECT ((created_at AT TIME ZONE 'UTC') + make_interval(mins => ?))::date AS day,
                               count(*) AS n
                          FROM model_event
                         WHERE created_at >= now() - make_interval(days => ?)
                         GROUP BY 1
                         ORDER BY 1
                        """,
                (rs, rowNum) -> new Overview.Day(rs.getObject("day", LocalDate.class), rs.getLong("n")),
                offsetMinutes, days);
    }

    private static Overview.Ranked ranked(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new Overview.Ranked(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("model_version"), rs.getDouble("value"));
    }
}
