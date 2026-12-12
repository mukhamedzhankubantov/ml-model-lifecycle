package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import com.mlops.modellifecycle.domain.DuplicateModel;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.persistence.ModelEntity;
import com.mlops.modellifecycle.persistence.ModelJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Not @Transactional: the test must see what really got committed. Rows are DELETEd, the table is never dropped. */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
@Import(ModelRegistrationServiceTest.TwoInserts.class)
class ModelRegistrationServiceTest {

    /** One transaction, two statements. The second one breaks the unique key. */
    static class TwoInserts {
        private final ModelJpaRepository models;

        TwoInserts(ModelJpaRepository models) {
            this.models = models;
        }

        @Transactional
        public void insertTwice(String key) {
            models.saveAndFlush(ModelEntity.draft(ModelId.newId(), new ModelKey(key), "first"));
            models.saveAndFlush(ModelEntity.draft(ModelId.newId(), new ModelKey(key), "second"));
        }
    }

    @Autowired
    ModelRegistrationService service;

    @Autowired
    TwoInserts twoInserts;

    @Autowired
    ModelJpaRepository models;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanRows() {
        jdbc.update("DELETE FROM ml_model");
    }

    @Test
    void registerStoresADraftAndReadsItBack() {
        ModelItem saved = service.register(new ModelKey("ML-17"), "Churn model");

        ModelItem read = service.get(saved.id());

        assertEquals(ModelStatus.DRAFT, read.status());
        assertEquals("ML-17", read.key().value());
        assertEquals("Churn model", read.name());
        assertNull(read.accuracy());
    }

    @Test
    void ifTheSecondStatementFailsTheWholeTransactionRollsBack() {
        assertThrows(DataIntegrityViolationException.class, () -> twoInserts.insertTwice("ML-ROLLBACK"));

        assertEquals(0, models.countByBusinessKey("ML-ROLLBACK"));
    }

    @Test
    void aSecondRegisterOfTheSameKeyThrowsAndLeavesTheFirstRow() {
        service.register(new ModelKey("ML-17"), "first");

        assertThrows(DuplicateModel.class, () -> service.register(new ModelKey("ML-17"), "second"));

        assertEquals(1, models.countByBusinessKey("ML-17"));
        assertEquals("first", jdbc.queryForObject("SELECT name FROM ml_model WHERE business_key = 'ML-17'",
                String.class));
    }

    @Test
    void getOfAnUnknownIdThrowsModelNotFound() {
        assertThrows(ModelNotFound.class, () -> service.get(ModelId.newId()));
    }
}
