package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest
@ActiveProfiles("dev")
class ModelPromotionServiceTest {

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

    private ModelId insert(String key, ModelStatus status) {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey(key), status, "Churn model");
        return id;
    }

    private ModelStatus statusOf(ModelId id) {
        return models.findById(id).orElseThrow().status();
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void leadPromotesEvaluatedModelAndRowChanges() {
        ModelId id = insert("ML-1", ModelStatus.EVALUATED);

        ModelItem promoted = promotion.promote(id, "admin", 0.91);

        assertEquals(ModelStatus.PRODUCTION, promoted.status());
        assertEquals(ModelStatus.PRODUCTION, statusOf(id));
        verify(registry).publish(id);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void unavailableRegistryFailsThePromoteAndRowDoesNotChange() {
        ModelId id = insert("ML-6", ModelStatus.EVALUATED);
        doThrow(new DownstreamUnavailable("downstream 503")).when(registry).publish(id);

        assertThrows(DownstreamUnavailable.class, () -> promotion.promote(id, "admin", 0.91));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void rejectingRegistryFailsThePromoteAndRowDoesNotChange() {
        ModelId id = insert("ML-7", ModelStatus.EVALUATED);
        doThrow(new DownstreamRejected("downstream 400")).when(registry).publish(id);

        assertThrows(DownstreamRejected.class, () -> promotion.promote(id, "admin", 0.91));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void secondPromoteReturnsTheModelAndDoesNotCallTheRegistryAgain() {
        ModelId id = insert("ML-8", ModelStatus.EVALUATED);

        promotion.promote(id, "admin", 0.91);
        ModelItem again = promotion.promote(id, "admin", 0.91);

        assertEquals(ModelStatus.PRODUCTION, again.status());
        verify(registry, times(1)).publish(id);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void retryAfterATimeoutPublishesAndPromotes() {
        ModelId id = insert("ML-9", ModelStatus.EVALUATED);
        doThrow(new DownstreamUnavailable("downstream 503")).doNothing().when(registry).publish(id);

        assertThrows(DownstreamUnavailable.class, () -> promotion.promote(id, "admin", 0.91));
        ModelItem retried = promotion.promote(id, "admin", 0.91);

        assertEquals(ModelStatus.PRODUCTION, retried.status());
        assertEquals(ModelStatus.PRODUCTION, statusOf(id));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void policyForbidsDraftToProductionAndRowDoesNotChange() {
        ModelId id = insert("ML-2", ModelStatus.DRAFT);

        assertThrows(PolicyViolation.class, () -> promotion.promote(id, "admin", 0.95));

        assertEquals(ModelStatus.DRAFT, statusOf(id));
        verify(registry, never()).publish(id);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void lowAccuracyIsRefusedAndRowDoesNotChange() {
        ModelId id = insert("ML-3", ModelStatus.EVALUATED);

        assertThrows(PolicyViolation.class, () -> promotion.promote(id, "admin", 0.50));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }

    private ModelId insertMeasured(String key, ModelMetrics metrics) {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey(key), ModelStatus.EVALUATED, "Churn model",
                new ModelDetails("", null, null, null, metrics), "aigerim");
        return id;
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aLowF1IsRefusedAndTheRegistryIsNeverCalled() {
        ModelId id = insertMeasured("ML-10", new ModelMetrics(0.9, 0.9, 0.62, 20.0));

        PolicyViolation refused = assertThrows(PolicyViolation.class, () -> promotion.promote(id, "admin", 0.95));

        assertTrue(refused.getMessage().contains("F1"));
        assertEquals(ModelStatus.EVALUATED, statusOf(id));
        verifyNoInteractions(registry);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aSlowModelIsRefusedAndTheRegistryIsNeverCalled() {
        ModelId id = insertMeasured("ML-11", new ModelMetrics(null, null, 0.9, 900.0));

        PolicyViolation refused = assertThrows(PolicyViolation.class, () -> promotion.promote(id, "admin", 0.95));

        assertTrue(refused.getMessage().contains("latency"));
        assertEquals(ModelStatus.EVALUATED, statusOf(id));
        verifyNoInteractions(registry);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void valuesExactlyOnTheLimitsPass() {
        ModelId id = insertMeasured("ML-12", new ModelMetrics(null, null, 0.70, 500.0));

        ModelItem promoted = promotion.promote(id, "admin", 0.80);

        assertEquals(ModelStatus.PRODUCTION, promoted.status());
        verify(registry).publish(id);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aModelWithNoMeasuredF1OrLatencyIsNotHeldBackByThem() {
        ModelId id = insertMeasured("ML-13", new ModelMetrics(0.9, 0.9, null, null));

        assertEquals(ModelStatus.PRODUCTION, promotion.promote(id, "admin", 0.95).status());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void missingModelIsNotFound() {
        assertThrows(ModelNotFound.class, () -> promotion.promote(ModelId.newId(), "admin", 0.95));
    }

    @Test
    @WithMockUser(username = "user", roles = "USER")
    void juniorRoleIsRefusedByTheMethodRuleAndRowDoesNotChange() {
        ModelId id = insert("ML-4", ModelStatus.EVALUATED);

        assertThrows(AccessDeniedException.class, () -> promotion.promote(id, "user", 0.95));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
        verifyNoInteractions(registry);
    }

    @Test
    void anonymousCallIsRefused() {
        ModelId id = insert("ML-5", ModelStatus.EVALUATED);

        assertThrows(org.springframework.security.core.AuthenticationException.class,
                () -> promotion.promote(id, "nobody", 0.95));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }
}
