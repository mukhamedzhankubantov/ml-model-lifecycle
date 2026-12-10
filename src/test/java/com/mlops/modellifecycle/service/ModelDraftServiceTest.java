package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.NotOwner;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class ModelDraftServiceTest {

    @Autowired
    ModelDraftService drafts;

    @Autowired
    ModelRegistrationService registration;

    @Autowired
    ModelEvaluationService evaluation;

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

    private ModelItem register(String key, String owner) {
        return registration.register(ModelId.newId(), new ModelKey(key), "Churn model",
                new ModelDetails("Predicts churn", "Gradient boosting", "XGBoost", "1.0.0",
                        new ModelMetrics(0.8, 0.7, 0.75, 40.0)), owner);
    }

    private static ModelDetails newDetails() {
        return new ModelDetails("Better churn", "Random forest", "scikit-learn", "1.0.1",
                new ModelMetrics(0.9, null, 0.85, 25.0));
    }

    private int eventCount() {
        return jdbc.queryForObject("SELECT count(*) FROM model_event", Integer.class);
    }

    /* ---------- edit ---------- */

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void theOwnerEditsADraftAndTheKeyOwnerAndStatusStay() throws InterruptedException {
        ModelItem item = register("D-1", "aigerim");
        Thread.sleep(5);

        ModelItem edited = drafts.update(item.id(), "aigerim", false, "Churn v2", newDetails());

        assertEquals("Churn v2", edited.name());
        assertEquals("Better churn", edited.details().description());
        assertEquals("Random forest", edited.details().algorithm());
        assertEquals("scikit-learn", edited.details().framework());
        assertEquals("1.0.1", edited.details().version());
        assertEquals(0.9, edited.details().metrics().precision());
        assertEquals(0.85, edited.details().metrics().f1());
        assertEquals(25.0, edited.details().metrics().latencyMs());
        assertEquals("D-1", edited.key().getValue());
        assertEquals("aigerim", edited.owner());
        assertEquals(ModelStatus.DRAFT, edited.status());
        assertTrue(edited.updatedAt().isAfter(item.updatedAt()));
        assertEquals(item.createdAt(), edited.createdAt());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void aValueLeftOutIsClearedSoAMeasurementCanBeTakenBack() {
        ModelItem item = register("D-2", "aigerim");

        ModelItem edited = drafts.update(item.id(), "aigerim", false, "Churn model", ModelDetails.none());

        assertTrue(edited.details().metrics().isEmpty());
        assertNull(edited.details().algorithm());
        assertNull(edited.details().framework());
        assertEquals("", edited.details().description());
        assertEquals("1.0.0", edited.details().version());
    }

    @Test
    @WithMockUser(username = "AIGERIM", roles = "USER")
    void theOwnerIsRecognisedWhateverTheLetterCase() {
        ModelItem item = register("D-3", "aigerim");

        ModelItem edited = drafts.update(item.id(), "AIGERIM", false, "Renamed", newDetails());

        assertEquals("Renamed", edited.name());
    }

    @Test
    @WithMockUser(username = "dana", roles = "USER")
    void anotherUserCannotEditAndNothingChanges() {
        ModelItem item = register("D-4", "aigerim");

        assertThrows(NotOwner.class, () -> drafts.update(item.id(), "dana", false, "Hijacked", newDetails()));

        assertEquals("Churn model", registration.get(item.id()).name());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void theAdminMayEditSomeoneElsesDraft() {
        ModelItem item = register("D-5", "aigerim");

        ModelItem edited = drafts.update(item.id(), "admin", true, "Fixed by admin", newDetails());

        assertEquals("Fixed by admin", edited.name());
        assertEquals("aigerim", edited.owner());
    }

    @Test
    @WithMockUser(username = "dana", roles = "USER")
    void aModelWithNoOwnerCanBeChangedOnlyByTheAdmin() {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey("D-6"), ModelStatus.DRAFT, "Old import");

        assertThrows(NotOwner.class, () -> drafts.update(id, "dana", false, "Mine now", newDetails()));
        assertThrows(NotOwner.class, () -> drafts.delete(id, "dana", false));
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void aModelThatWasEvaluatedCannotBeEdited() {
        ModelItem item = register("D-7", "aigerim");
        evaluation.evaluate(item.id(), "aigerim");

        PolicyViolation refused = assertThrows(PolicyViolation.class,
                () -> drafts.update(item.id(), "aigerim", false, "Changed after review", newDetails()));

        assertTrue(refused.getMessage().contains("EVALUATED"));
        assertEquals("Churn model", registration.get(item.id()).name());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void editingAMissingModelIsNotFound() {
        assertThrows(ModelNotFound.class,
                () -> drafts.update(ModelId.newId(), "aigerim", false, "Nobody", newDetails()));
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void editingDoesNotAddAStepToTheHistory() {
        ModelItem item = register("D-8", "aigerim");

        drafts.update(item.id(), "aigerim", false, "Churn v2", newDetails());

        assertEquals(List.of(ModelEvent.REGISTERED),
                registration.history(item.id()).stream().map(ModelEvent::type).toList());
    }

    /* ---------- delete ---------- */

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void theOwnerDeletesADraftAndItsHistoryGoesToo() {
        ModelItem item = register("D-9", "aigerim");
        assertEquals(1, eventCount());

        drafts.delete(item.id(), "aigerim", false);

        assertTrue(models.findById(item.id()).isEmpty());
        assertEquals(0, eventCount());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void aDeletedDraftFreesItsBusinessKey() {
        ModelItem item = register("D-10", "aigerim");

        drafts.delete(item.id(), "aigerim", false);

        assertEquals("D-10", register("D-10", "aigerim").key().getValue());
    }

    @Test
    @WithMockUser(username = "dana", roles = "USER")
    void anotherUserCannotDeleteAndTheDraftStays() {
        ModelItem item = register("D-11", "aigerim");

        assertThrows(NotOwner.class, () -> drafts.delete(item.id(), "dana", false));

        assertTrue(models.findById(item.id()).isPresent());
        assertEquals(1, eventCount());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void theAdminMayDeleteSomeoneElsesDraft() {
        ModelItem item = register("D-12", "aigerim");

        drafts.delete(item.id(), "admin", true);

        assertTrue(models.findById(item.id()).isEmpty());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void anEvaluatedModelCannotBeDeletedAndItsHistoryStays() {
        ModelItem item = register("D-13", "aigerim");
        evaluation.evaluate(item.id(), "aigerim");

        PolicyViolation refused = assertThrows(PolicyViolation.class,
                () -> drafts.delete(item.id(), "aigerim", false));

        assertTrue(refused.getMessage().contains("EVALUATED"));
        assertTrue(models.findById(item.id()).isPresent());
        assertEquals(2, eventCount());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void evenTheAdminCannotDeleteAModelThatIsInProductionOrRejected() {
        ModelId production = ModelId.newId();
        ModelId rejected = ModelId.newId();
        models.insert(production, new ModelKey("D-14"), ModelStatus.PRODUCTION, "Live", ModelDetails.none(), "aigerim");
        models.insert(rejected, new ModelKey("D-15"), ModelStatus.REJECTED, "Refused", ModelDetails.none(), "aigerim");

        assertThrows(PolicyViolation.class, () -> drafts.delete(production, "admin", true));
        assertThrows(PolicyViolation.class, () -> drafts.delete(rejected, "admin", true));

        assertTrue(models.findById(production).isPresent());
        assertTrue(models.findById(rejected).isPresent());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void deletingAMissingModelIsNotFound() {
        assertThrows(ModelNotFound.class, () -> drafts.delete(ModelId.newId(), "aigerim", false));
    }

    /* ---------- the guard in the SQL, for a model that changes under the caller's feet ---------- */

    @Test
    void theStatementsThemselvesRefuseAModelThatIsNotADraft() {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey("D-16"), ModelStatus.EVALUATED, "Churn model");

        assertFalse(models.updateDraft(id, "Changed", ModelDetails.none()));
        assertFalse(models.deleteDraft(id));

        assertEquals("Churn model", models.findById(id).orElseThrow().name());
    }

    @Test
    void theStatementsDoNothingForAMissingModel() {
        assertFalse(models.updateDraft(ModelId.newId(), "Nobody", ModelDetails.none()));
        assertFalse(models.deleteDraft(ModelId.newId()));
    }

    /* ---------- who may call ---------- */

    @Test
    void anonymousCallsAreRefused() {
        ModelItem item = register("D-17", "aigerim");

        assertThrows(AuthenticationException.class,
                () -> drafts.update(item.id(), "aigerim", false, "Anon", newDetails()));
        assertThrows(AuthenticationException.class, () -> drafts.delete(item.id(), "aigerim", false));

        assertTrue(models.findById(item.id()).isPresent());
    }
}
