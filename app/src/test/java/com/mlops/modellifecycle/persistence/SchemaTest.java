package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The table comes from Flyway V1, not from Hibernate. The database itself refuses bad rows. */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
class SchemaTest {

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanRows() {
        jdbc.update("DELETE FROM ml_model");
    }

    private void insert(String key, String status, Double accuracy) {
        jdbc.update("INSERT INTO ml_model (id, business_key, name, status, accuracy) VALUES (?, ?, 'm', ?, ?)",
                UUID.randomUUID(), key, status, accuracy);
    }

    @Test
    void flywayV1ranAndIsTheOnlyMigration() {
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version IS NOT NULL", Integer.class));
    }

    @Test
    void thereIsNoUserTable() {
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() "
                        + "AND table_name IN ('app_user', 'users')", Integer.class));
    }

    @Test
    void theCheckListsOnlyTheThreeStatuses() {
        insert("ML-1", "DRAFT", null);
        insert("ML-2", "EVALUATED", 0.9);
        insert("ML-3", "PRODUCTION", 0.9);

        assertThrows(DataIntegrityViolationException.class, () -> insert("ML-4", "ARCHIVED", null));
    }

    @Test
    void theBusinessKeyIsUnique() {
        insert("ML-1", "DRAFT", null);

        assertThrows(DataIntegrityViolationException.class, () -> insert("ML-1", "DRAFT", null));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ml_model", Integer.class));
    }

    @Test
    void accuracyOutsideZeroToOneIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> insert("ML-1", "EVALUATED", 1.5));
    }
}
