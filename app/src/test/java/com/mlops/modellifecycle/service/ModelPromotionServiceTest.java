package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.PolicyViolation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The required call: the registry (the one mocked outbound port) runs before the status column is written.
 * A failed call leaves the row EVALUATED and the registry is asked once, never in a loop.
 */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
class ModelPromotionServiceTest {

    @Autowired
    ModelRegistrationService registration;

    @Autowired
    ModelEvaluationService evaluation;

    @Autowired
    ModelPromotionService promotion;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ModelRegistryPort registry;

    @BeforeEach
    void cleanRows() {
        jdbc.update("DELETE FROM ml_model");
    }

    private ModelId evaluated(String key, double accuracy) {
        ModelItem draft = registration.register(new ModelKey(key), "model " + key);
        evaluation.evaluate(draft.id(), accuracy);
        return draft.id();
    }

    private String statusOf(ModelId id) {
        return jdbc.queryForObject("SELECT status FROM ml_model WHERE id = ?", String.class, id.value());
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void promoteWritesProductionAfterOneRegistryCall() {
        ModelId id = evaluated("ML-1", 0.91);

        ModelItem result = promotion.promote(id, "lead");

        assertEquals(ModelStatus.PRODUCTION, result.status());
        assertEquals("PRODUCTION", statusOf(id));
        verify(registry, times(1)).publish(id);
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void registryTimeoutLeavesTheRowEvaluated() {
        ModelId id = evaluated("ML-2", 0.91);
        doThrow(new DownstreamUnavailable("downstream timeout or unreachable")).when(registry).publish(any());

        assertThrows(DownstreamUnavailable.class, () -> promotion.promote(id, "lead"));

        assertEquals("EVALUATED", statusOf(id));
        verify(registry, times(1)).publish(id);
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void registryRefusalLeavesTheRowEvaluated() {
        ModelId id = evaluated("ML-3", 0.91);
        doThrow(new DownstreamRejected("downstream 404")).when(registry).publish(any());

        assertThrows(DownstreamRejected.class, () -> promotion.promote(id, "lead"));

        assertEquals("EVALUATED", statusOf(id));
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void aRetryAfterATimeoutPromotes() {
        ModelId id = evaluated("ML-4", 0.91);
        doThrow(new DownstreamUnavailable("timeout")).doNothing().when(registry).publish(any());

        assertThrows(DownstreamUnavailable.class, () -> promotion.promote(id, "lead"));
        promotion.promote(id, "lead");

        assertEquals("PRODUCTION", statusOf(id));
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void aSecondPromoteDoesNotCallTheRegistryAgain() {
        ModelId id = evaluated("ML-5", 0.91);
        doNothing().when(registry).publish(any());

        promotion.promote(id, "lead");
        promotion.promote(id, "lead");

        verify(registry, times(1)).publish(id);
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void accuracyBelowTheThresholdStopsBeforeTheRegistryIsCalled() {
        ModelId id = evaluated("ML-6", 0.50);

        assertThrows(PolicyViolation.class, () -> promotion.promote(id, "lead"));

        assertEquals("EVALUATED", statusOf(id));
        verify(registry, never()).publish(any());
    }

    @Test
    @WithMockUser(username = "lead", roles = "LEAD")
    void aDraftCannotSkipEvaluation() {
        ModelId id = registration.register(new ModelKey("ML-7"), "draft").id();

        assertThrows(PolicyViolation.class, () -> promotion.promote(id, "lead"));

        assertEquals("DRAFT", statusOf(id));
        verifyNoInteractions(registry);
    }

    @Test
    @WithMockUser(username = "scientist", roles = "SCIENTIST")
    void theScientistRoleIsRefusedAtTheServiceToo() {
        ModelId id = evaluated("ML-8", 0.91);

        assertThrows(AccessDeniedException.class, () -> promotion.promote(id, "scientist"));

        assertEquals("EVALUATED", statusOf(id));
        verifyNoInteractions(registry);
    }
}
