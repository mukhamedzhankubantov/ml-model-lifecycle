package com.mlops.modellifecycle.persistence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * db/demo.sql is generated, but what it promises is checked here: it can be loaded twice, every model has
 * a believable history, and a model "in production" really meets the rules the application enforces.
 */
@SpringBootTest
@ActiveProfiles("dev")
class DemoDataTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    Environment env;

    @BeforeEach
    void emptyRegistry() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
    }

    private void load() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource("db/demo.sql"));
        populator.setSqlScriptEncoding("UTF-8");
        populator.execute(dataSource);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void loadsAFewHundredModelsWithTheirHistory() {
        load();

        assertTrue(count("SELECT count(*) FROM ml_model") >= 200, "models");
        assertTrue(count("SELECT count(*) FROM model_event") > count("SELECT count(*) FROM ml_model"), "steps");
        assertEquals(4, count("SELECT count(DISTINCT status) FROM ml_model"), "every status is present");
    }

    @Test
    void loadingItAgainChangesNothing() {
        load();
        int models = count("SELECT count(*) FROM ml_model");
        int steps = count("SELECT count(*) FROM model_event");

        load();

        assertEquals(models, count("SELECT count(*) FROM ml_model"));
        assertEquals(steps, count("SELECT count(*) FROM model_event"));
    }

    @Test
    void aModelThatWasDeletedComesBackOnlyWithItsOwnHistory() {
        load();
        int steps = count("SELECT count(*) FROM model_event");
        jdbc.update("DELETE FROM ml_model WHERE business_key = 'DEMO-0001'");

        load();

        assertEquals(1, count("SELECT count(*) FROM ml_model WHERE business_key = 'DEMO-0001'"));
        assertEquals(steps, count("SELECT count(*) FROM model_event"));
    }

    @Test
    void everyModelStartsWithItsRegistration() {
        load();

        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                 WHERE (SELECT count(*) FROM model_event e WHERE e.model_id = m.id AND e.event_type = 'REGISTERED') <> 1
                """));
    }

    @Test
    void theHistoryAgreesWithTheStatus() {
        load();

        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                 WHERE m.status = 'PRODUCTION'
                   AND NOT EXISTS (SELECT 1 FROM model_event e WHERE e.model_id = m.id AND e.event_type = 'PROMOTED'
                                      AND e.actor = 'admin')
                """), "production without a promotion by the admin");
        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                 WHERE m.status = 'REJECTED'
                   AND NOT EXISTS (SELECT 1 FROM model_event e WHERE e.model_id = m.id AND e.event_type = 'REJECTED'
                                      AND e.note = m.decision_note AND m.decision_note IS NOT NULL)
                """), "rejected without the reason in its history");
        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                 WHERE m.status IN ('DRAFT', 'EVALUATED')
                   AND EXISTS (SELECT 1 FROM model_event e WHERE e.model_id = m.id
                                  AND e.event_type IN ('PROMOTED', 'REJECTED'))
                """), "a decision on a model that was never decided");
    }

    @Test
    void theStepsOfAModelAreInTheOrderTheLifecycleAllows() {
        load();

        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                  JOIN model_event r ON r.model_id = m.id AND r.event_type = 'REGISTERED'
                  JOIN model_event e ON e.model_id = m.id AND e.event_type = 'EVALUATED'
                 WHERE e.created_at < r.created_at
                """), "evaluated before it was registered");
        assertEquals(0, count("""
                SELECT count(*) FROM ml_model m
                  JOIN model_event e ON e.model_id = m.id AND e.event_type = 'EVALUATED'
                  JOIN model_event d ON d.model_id = m.id AND d.event_type IN ('PROMOTED', 'REJECTED')
                 WHERE d.created_at < e.created_at
                """), "decided before it was evaluated");
        assertEquals(0, count("SELECT count(*) FROM model_event WHERE created_at > now()"), "steps in the future");
        assertEquals(0, count("SELECT count(*) FROM ml_model WHERE updated_at < created_at"));
    }

    @Test
    void aModelInProductionMeetsTheRulesTheApplicationEnforces() {
        load();

        assertEquals(0, count("""
                SELECT count(*) FROM ml_model
                 WHERE status = 'PRODUCTION'
                   AND (accuracy IS NULL OR accuracy < 0.80 OR f1_score < 0.70 OR latency_ms > 500)
                """));
    }

    @Test
    void theTwoWeeksBeforeTodayAreNotEmpty() {
        load();

        assertTrue(count("SELECT count(*) FROM model_event WHERE created_at > now() - interval '14 days'") > 20);
    }

    @Test
    void onlyTheDevProfileLoadsTheDemoModels() throws IOException {
        assertTrue(env.getRequiredProperty("spring.sql.init.data-locations").contains("db/demo.sql"));
        assertFalse(Files.readString(Path.of("src/main/resources/application.yaml")).contains("demo"),
                "the base configuration is read by every profile");
        assertFalse(Files.readString(Path.of("src/main/resources/application-prod.yaml")).contains("demo"),
                "the prod profile must not load invented models");
    }

    @Test
    void theDemoDataCreatesNoAccountSoNobodyCanSignInWithAnInventedPassword() {
        int accounts = count("SELECT count(*) FROM app_user");

        load();

        assertEquals(accounts, count("SELECT count(*) FROM app_user"));
    }
}
