package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ActivityEntry;
import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class ActivityServiceTest {

    @Autowired
    ActivityService activity;

    @Autowired
    ModelRegistrationService registration;

    @Autowired
    ModelEvaluationService evaluation;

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
                new ModelDetails("d", null, null, "2.0.0"), "aigerim");
    }

    @Test
    void nothingHappenedYetMeansAnEmptyFeed() {
        assertTrue(activity.recent(10).isEmpty());
    }

    @Test
    @WithMockUser(username = "aigerim", roles = "USER")
    void stepsOfAllModelsComeNewestFirstWithTheModelNameAndVersion() {
        ModelItem first = register("ML-1", "Churn");
        ModelItem second = register("ML-2", "Fraud");
        evaluation.evaluate(first.id(), "aigerim");

        List<ActivityEntry> feed = activity.recent(10);

        assertEquals(3, feed.size());
        assertEquals(ModelEvent.EVALUATED, feed.get(0).type());
        assertEquals("Churn", feed.get(0).modelName());
        assertEquals("ML-1", feed.get(0).businessKey());
        assertEquals("2.0.0", feed.get(0).version());
        assertEquals("Fraud", feed.get(1).modelName());
        assertEquals(ModelStatus.DRAFT, feed.get(1).to());
        assertEquals(second.id().getValue(), feed.get(1).modelId());
    }

    @Test
    void theLimitIsKeptBetweenOneAndFiveHundred() {
        register("ML-3", "A");
        register("ML-4", "B");

        assertEquals(1, activity.recent(0).size());
        assertEquals(1, activity.recent(-5).size());
        assertEquals(1, activity.recent(1).size());
        assertEquals(2, activity.recent(100000).size());
    }
}
