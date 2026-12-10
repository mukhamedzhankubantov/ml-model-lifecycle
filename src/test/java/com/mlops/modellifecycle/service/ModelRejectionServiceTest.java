package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest
@ActiveProfiles("dev")
class ModelRejectionServiceTest {

    @Autowired
    ModelRejectionService rejection;

    @Autowired
    ModelPromotionService promotion;

    @Autowired
    ModelRegistrationService registration;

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
        models.insert(id, new ModelKey(key), status, "Fraud model");
        return id;
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminRejectsAnEvaluatedModelAndTheReasonIsKept() {
        ModelId id = insert("ML-1", ModelStatus.EVALUATED);

        ModelItem rejected = rejection.reject(id, "admin", "Recall is 0.41");

        assertEquals(ModelStatus.REJECTED, rejected.status());
        assertEquals("Recall is 0.41", rejected.decisionNote());
        assertEquals(ModelStatus.REJECTED, models.findById(id).orElseThrow().status());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void rejectingWritesAHistoryStepWithTheReason() {
        ModelId id = insert("ML-2", ModelStatus.EVALUATED);

        rejection.reject(id, "admin", "Too slow");

        List<ModelEvent> history = registration.history(id);
        ModelEvent last = history.get(history.size() - 1);
        assertEquals(ModelEvent.REJECTED, last.type());
        assertEquals(ModelStatus.EVALUATED, last.from());
        assertEquals(ModelStatus.REJECTED, last.to());
        assertEquals("admin", last.actor());
        assertEquals("Too slow", last.note());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aDraftModelCannotBeRejectedAndStaysADraft() {
        ModelId id = insert("ML-3", ModelStatus.DRAFT);

        assertThrows(PolicyViolation.class, () -> rejection.reject(id, "admin", "No"));

        assertEquals(ModelStatus.DRAFT, models.findById(id).orElseThrow().status());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aProductionModelCannotBeRejected() {
        ModelId id = insert("ML-4", ModelStatus.PRODUCTION);

        assertThrows(PolicyViolation.class, () -> rejection.reject(id, "admin", "No"));

        assertEquals(ModelStatus.PRODUCTION, models.findById(id).orElseThrow().status());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void aRejectedModelIsFinalSoItCannotBePromotedOrRejectedAgain() {
        ModelId id = insert("ML-5", ModelStatus.EVALUATED);
        rejection.reject(id, "admin", "No");

        assertThrows(PolicyViolation.class, () -> promotion.promote(id, "admin", 0.99));
        assertThrows(PolicyViolation.class, () -> rejection.reject(id, "admin", "Again"));

        assertEquals(ModelStatus.REJECTED, models.findById(id).orElseThrow().status());
        verifyNoInteractions(registry);
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void anOrdinaryUserCannotReject() {
        ModelId id = insert("ML-6", ModelStatus.EVALUATED);

        assertThrows(AccessDeniedException.class, () -> rejection.reject(id, "aigerim", "No"));

        assertEquals(ModelStatus.EVALUATED, models.findById(id).orElseThrow().status());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void rejectingAMissingModelIsNotFound() {
        assertThrows(ModelNotFound.class, () -> rejection.reject(ModelId.newId(), "admin", "No"));
    }
}
