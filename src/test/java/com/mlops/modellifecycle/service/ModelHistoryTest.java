package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("dev")
class ModelHistoryTest {

    @Autowired
    ModelRegistrationService registration;

    @Autowired
    ModelEvaluationService evaluation;

    @Autowired
    ModelPromotionService promotion;

    @Autowired
    ModelJdbc models;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ModelRegistryPort registry;

    @BeforeEach
    void cleanDatabase() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
    }

    private ModelItem register(String key, String name) {
        return registration.register(ModelId.newId(), new ModelKey(key), name,
                new ModelDetails("Predicts churn", "Gradient boosting", "XGBoost", "2.1.0"), "aigerim");
    }

    @Test
    void registeredModelKeepsItsDetailsOwnerAndDates() {
        ModelItem item = register("ML-1", "Churn model");

        assertEquals("Predicts churn", item.details().description());
        assertEquals("Gradient boosting", item.details().algorithm());
        assertEquals("XGBoost", item.details().framework());
        assertEquals("2.1.0", item.details().version());
        assertEquals("aigerim", item.owner());
        assertNull(item.accuracy());
        assertNotNull(item.createdAt());
        assertNotNull(item.updatedAt());
    }

    @Test
    void blankDetailsFallBackToNothingAndVersionOne() {
        ModelItem item = registration.register(ModelId.newId(), new ModelKey("ML-2"), "Plain",
                new ModelDetails("  ", " ", "", null), "aigerim");

        assertEquals("", item.details().description());
        assertNull(item.details().algorithm());
        assertNull(item.details().framework());
        assertEquals("1.0.0", item.details().version());
    }

    @Test
    void registeringWritesTheFirstHistoryStep() {
        ModelItem item = register("ML-3", "Churn model");

        List<ModelEvent> history = registration.history(item.id());

        assertEquals(1, history.size());
        assertEquals(ModelEvent.REGISTERED, history.get(0).type());
        assertNull(history.get(0).from());
        assertEquals(ModelStatus.DRAFT, history.get(0).to());
        assertEquals("aigerim", history.get(0).actor());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void evaluateAndPromoteAppendStepsAndPromoteKeepsTheAccuracy() {
        ModelItem item = register("ML-4", "Churn model");

        evaluation.evaluate(item.id(), "aigerim");
        ModelItem promoted = promotion.promote(item.id(), "admin", 0.93);

        assertEquals(ModelStatus.PRODUCTION, promoted.status());
        assertEquals(0.93, promoted.accuracy());
        assertEquals("Churn model", promoted.name());
        assertEquals("aigerim", promoted.owner());

        List<ModelEvent> history = registration.history(item.id());
        assertEquals(List.of(ModelEvent.REGISTERED, ModelEvent.EVALUATED, ModelEvent.PROMOTED),
                history.stream().map(ModelEvent::type).toList());
        assertEquals(ModelStatus.EVALUATED, history.get(2).from());
        assertEquals(0.93, history.get(2).accuracy());
        assertEquals("admin", history.get(2).actor());
    }

    @Test
    void historyOfMissingModelIsNotFound() {
        assertThrows(ModelNotFound.class, () -> registration.history(ModelId.newId()));
    }

    @Test
    void listIsNewestFirst() throws InterruptedException {
        register("ML-5", "First");
        Thread.sleep(5);
        register("ML-6", "Second");

        List<ModelItem> all = registration.page(ModelQuery.everything(), 0, 50).items();

        assertEquals(List.of("Second", "First"), all.stream().map(ModelItem::name).toList());
    }

    @Test
    void accuracyOutsideZeroToOneIsRejectedByTheDatabase() {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey("ML-7"), ModelStatus.EVALUATED, "Churn model");

        assertThrows(DataIntegrityViolationException.class,
                () -> models.updateStatus(id, ModelStatus.EVALUATED, ModelStatus.PRODUCTION, 1.5));
    }

    @Test
    void deletingAModelRemovesItsHistory() {
        ModelItem item = register("ML-8", "Churn model");

        jdbc.update("DELETE FROM ml_model WHERE id = ?", item.id().getValue());

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM model_event", Integer.class));
    }

    @Test
    void metricsGivenAtRegistrationAreKept() {
        ModelItem item = registration.register(ModelId.newId(), new ModelKey("ML-9"), "Fraud",
                new ModelDetails("d", "Random forest", "scikit-learn", "1.0.0",
                        new ModelMetrics(0.9, 0.8, 0.85, 12.5)), "aigerim");

        assertEquals(0.9, item.details().metrics().precision());
        assertEquals(0.8, item.details().metrics().recall());
        assertEquals(0.85, item.details().metrics().f1());
        assertEquals(12.5, item.details().metrics().latencyMs());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void evaluateStoresTheGivenValuesAndKeepsTheOthers() {
        ModelItem item = registration.register(ModelId.newId(), new ModelKey("ML-10"), "Fraud",
                new ModelDetails("d", null, null, null, new ModelMetrics(0.9, null, null, 20.0)), "aigerim");

        ModelItem evaluated = evaluation.evaluate(item.id(), "aigerim", new ModelMetrics(null, 0.7, 0.79, null));

        assertEquals(ModelStatus.EVALUATED, evaluated.status());
        assertEquals(0.9, evaluated.details().metrics().precision());
        assertEquals(0.7, evaluated.details().metrics().recall());
        assertEquals(0.79, evaluated.details().metrics().f1());
        assertEquals(20.0, evaluated.details().metrics().latencyMs());
    }

    @Test
    void aMetricOutsideTheRangeIsRejectedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> registration.register(
                ModelId.newId(), new ModelKey("ML-11"), "Bad",
                new ModelDetails("d", null, null, null, new ModelMetrics(1.5, null, null, null)), "aigerim"));
    }
}
