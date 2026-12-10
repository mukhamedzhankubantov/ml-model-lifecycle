package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelPage;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelSort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.StatusCounts;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class ModelPagingTest {

    @Autowired
    ModelJdbc models;

    @Autowired
    ModelRegistrationService service;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
    }

    private ModelId add(String key, String name, ModelStatus status, String owner, String algorithm,
                        String framework, String description, Double accuracy) {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey(key), status, name,
                new ModelDetails(description, algorithm, framework, "1.0.0", ModelMetrics.none()), owner);
        if (accuracy != null) {
            jdbc.update("UPDATE ml_model SET accuracy = ? WHERE id = ?", accuracy, id.getValue());
        }
        return id;
    }

    private ModelId add(String key, String name, ModelStatus status, String owner) {
        return add(key, name, status, owner, null, null, "", null);
    }

    private static List<String> names(ModelPage page) {
        return page.items().stream().map(ModelItem::name).toList();
    }

    private ModelPage page(ModelQuery query, int page, int size) {
        return service.page(query, page, size);
    }

    /* ---------- walking the pages ---------- */

    @Test
    void walkingThePagesShowsEveryModelExactlyOnce() {
        for (int i = 1; i <= 23; i++) {
            add("P-" + i, "Model " + i, ModelStatus.DRAFT, "aigerim");
        }

        Set<String> seen = new HashSet<>();
        List<Integer> sizes = new ArrayList<>();
        for (int p = 0; p < 3; p++) {
            ModelPage result = page(ModelQuery.everything(), p, 10);
            assertEquals(23, result.total());
            sizes.add(result.items().size());
            result.items().forEach(m -> assertTrue(seen.add(m.key().getValue()), "twice: " + m.key().getValue()));
        }

        assertEquals(List.of(10, 10, 3), sizes);
        assertEquals(23, seen.size());
    }

    @Test
    void modelsThatShareTheSameMomentAreNeverSkippedOrRepeated() {
        for (int i = 1; i <= 20; i++) {
            add("T-" + i, "Same name", ModelStatus.DRAFT, "aigerim");
        }
        jdbc.update("UPDATE ml_model SET created_at = now(), updated_at = now()");

        for (ModelSort sort : ModelSort.values()) {
            Set<String> seen = new HashSet<>();
            for (int p = 0; p < 4; p++) {
                page(new ModelQuery(null, null, null, sort), p, 7)
                        .items().forEach(m -> assertTrue(seen.add(m.key().getValue()), sort + " repeated " + m.key()));
            }
            assertEquals(20, seen.size(), "sort " + sort);
        }
    }

    @Test
    void aPageBeyondTheEndIsEmptyButTheTotalIsStillTold() {
        add("E-1", "Only", ModelStatus.DRAFT, "aigerim");

        ModelPage result = page(ModelQuery.everything(), 5, 10);

        assertTrue(result.items().isEmpty());
        assertEquals(1, result.total());
    }

    @Test
    void anEmptyRegistryHasNoModelsAndATotalOfZero() {
        ModelPage result = page(ModelQuery.everything(), 0, 10);

        assertTrue(result.items().isEmpty());
        assertEquals(0, result.total());
    }

    @Test
    void oneRequestNeverReturnsMoreThanFiveHundredModels() {
        jdbc.update("""
                INSERT INTO ml_model (id, business_key, status, name)
                SELECT gen_random_uuid(), 'BULK-' || n, 'DRAFT', 'Bulk ' || n FROM generate_series(1, 520) AS n
                """);

        ModelPage huge = page(ModelQuery.everything(), 0, 100_000);
        ModelPage second = page(ModelQuery.everything(), 1, 100_000);

        assertEquals(500, huge.items().size());
        assertEquals(520, huge.total());
        assertEquals(20, second.items().size());
    }

    @Test
    void aSizeBelowOneAndANegativePageAreMadeSensible() {
        add("S-1", "A", ModelStatus.DRAFT, "aigerim");
        add("S-2", "B", ModelStatus.DRAFT, "aigerim");

        ModelPage result = page(ModelQuery.everything(), -4, 0);

        assertEquals(1, result.items().size());
        assertEquals(2, result.total());
    }

    /* ---------- filters ---------- */

    @Test
    void theStatusFilterCountsOnlyThatStatus() {
        add("F-1", "One", ModelStatus.DRAFT, "aigerim");
        add("F-2", "Two", ModelStatus.EVALUATED, "aigerim");
        add("F-3", "Three", ModelStatus.EVALUATED, "aigerim");

        ModelPage result = page(new ModelQuery(ModelStatus.EVALUATED, null, null, ModelSort.NAME), 0, 10);

        assertEquals(List.of("Three", "Two"), names(result));
        assertEquals(2, result.total());
    }

    @Test
    void theOwnerFilterIgnoresLetterCase() {
        add("O-1", "Mine", ModelStatus.DRAFT, "Aigerim");
        add("O-2", "Theirs", ModelStatus.DRAFT, "dana");

        assertEquals(List.of("Mine"), names(page(new ModelQuery(null, null, "aIGERIM", null), 0, 10)));
    }

    @Test
    void textIsFoundInEveryDescriptiveFieldWhateverTheLetterCase() {
        add("K-100", "Alpha", ModelStatus.DRAFT, "someone", null, null, "", null);
        add("K-2", "Beta", ModelStatus.DRAFT, "zulu", null, null, "", null);
        add("K-3", "Gamma", ModelStatus.DRAFT, "x", "Random forest", null, "", null);
        add("K-4", "Delta", ModelStatus.DRAFT, "x", null, "PyTorch", "", null);
        add("K-5", "Epsilon", ModelStatus.DRAFT, "x", null, null, "Predicts CHURN of customers", null);

        assertEquals(List.of("Alpha"), names(page(new ModelQuery(null, "alp", null, null), 0, 10)));
        assertEquals(List.of("Alpha"), names(page(new ModelQuery(null, "k-100", null, null), 0, 10)));
        assertEquals(List.of("Beta"), names(page(new ModelQuery(null, "ZUL", null, null), 0, 10)));
        assertEquals(List.of("Gamma"), names(page(new ModelQuery(null, "forest", null, null), 0, 10)));
        assertEquals(List.of("Delta"), names(page(new ModelQuery(null, "torch", null, null), 0, 10)));
        assertEquals(List.of("Epsilon"), names(page(new ModelQuery(null, "churn", null, null), 0, 10)));
    }

    @Test
    void percentAndUnderscoreInTheTextMatchThemselvesAndNothingElse() {
        add("W-1", "100% sure", ModelStatus.DRAFT, "x");
        add("W-2", "a_b", ModelStatus.DRAFT, "x");
        add("W-3", "axb", ModelStatus.DRAFT, "x");
        add("W-4", "back\\slash", ModelStatus.DRAFT, "x");

        assertEquals(List.of("100% sure"), names(page(new ModelQuery(null, "%", null, null), 0, 10)));
        assertEquals(List.of("a_b"), names(page(new ModelQuery(null, "a_b", null, null), 0, 10)));
        assertEquals(List.of("back\\slash"), names(page(new ModelQuery(null, "k\\s", null, null), 0, 10)));
    }

    @Test
    void anAttemptToInjectSqlThroughTheTextIsJustText() {
        add("I-1", "Safe", ModelStatus.DRAFT, "x");

        ModelPage result = page(new ModelQuery(null, "'; DROP TABLE ml_model; --", null, null), 0, 10);

        assertEquals(0, result.total());
        assertEquals(1, page(ModelQuery.everything(), 0, 10).total());
    }

    @Test
    void filtersCombine() {
        add("C-1", "Churn A", ModelStatus.DRAFT, "aigerim");
        add("C-2", "Churn B", ModelStatus.EVALUATED, "aigerim");
        add("C-3", "Churn C", ModelStatus.EVALUATED, "dana");
        add("C-4", "Fraud", ModelStatus.EVALUATED, "aigerim");

        ModelPage result = page(new ModelQuery(ModelStatus.EVALUATED, "churn", "aigerim", null), 0, 10);

        assertEquals(List.of("Churn B"), names(result));
        assertEquals(1, result.total());
    }

    /* ---------- orders ---------- */

    @Test
    void newestFirstIsTheDefaultOrder() throws InterruptedException {
        add("N-1", "First", ModelStatus.DRAFT, "x");
        Thread.sleep(5);
        add("N-2", "Second", ModelStatus.DRAFT, "x");

        assertEquals(List.of("Second", "First"), names(page(ModelQuery.everything(), 0, 10)));
    }

    @Test
    void nameOrderIgnoresLetterCase() {
        add("A-1", "banana", ModelStatus.DRAFT, "x");
        add("A-2", "Apple", ModelStatus.DRAFT, "x");
        add("A-3", "cherry", ModelStatus.DRAFT, "x");

        assertEquals(List.of("Apple", "banana", "cherry"),
                names(page(new ModelQuery(null, null, null, ModelSort.NAME), 0, 10)));
    }

    @Test
    void accuracyOrderPutsTheBestFirstAndTheUnmeasuredLast() {
        add("Q-1", "Low", ModelStatus.PRODUCTION, "x", null, null, "", 0.81);
        add("Q-2", "None", ModelStatus.DRAFT, "x");
        add("Q-3", "High", ModelStatus.PRODUCTION, "x", null, null, "", 0.97);

        assertEquals(List.of("High", "Low", "None"),
                names(page(new ModelQuery(null, null, null, ModelSort.ACCURACY), 0, 10)));
    }

    @Test
    void waitingOrderPutsTheLongestUnchangedFirstAndUpdatedTheMostRecent() {
        ModelId old = add("U-1", "Old", ModelStatus.EVALUATED, "x");
        ModelId recent = add("U-2", "Recent", ModelStatus.EVALUATED, "x");
        jdbc.update("UPDATE ml_model SET updated_at = now() - interval '3 days' WHERE id = ?", old.getValue());
        jdbc.update("UPDATE ml_model SET updated_at = now() - interval '1 hour' WHERE id = ?", recent.getValue());

        assertEquals(List.of("Old", "Recent"), names(page(new ModelQuery(null, null, null, ModelSort.WAITING), 0, 10)));
        assertEquals(List.of("Recent", "Old"), names(page(new ModelQuery(null, null, null, ModelSort.UPDATED), 0, 10)));
    }

    /* ---------- counts ---------- */

    @Test
    void countsSplitTheModelsByStatus() {
        add("D-1", "a", ModelStatus.DRAFT, "x");
        add("D-2", "b", ModelStatus.DRAFT, "x");
        add("D-3", "c", ModelStatus.EVALUATED, "x");
        add("D-4", "d", ModelStatus.PRODUCTION, "x");
        add("D-5", "e", ModelStatus.REJECTED, "x");
        add("D-6", "f", ModelStatus.REJECTED, "x");

        StatusCounts counts = service.counts(null);

        assertEquals(new StatusCounts(2, 1, 1, 2), counts);
        assertEquals(6, counts.total());
    }

    @Test
    void countsCanBeLimitedToOneOwnerWhateverTheLetterCase() {
        add("M-1", "a", ModelStatus.DRAFT, "Aigerim");
        add("M-2", "b", ModelStatus.PRODUCTION, "aigerim");
        add("M-3", "c", ModelStatus.DRAFT, "dana");

        assertEquals(new StatusCounts(1, 0, 1, 0), service.counts("AIGERIM"));
        assertEquals(new StatusCounts(2, 0, 1, 0), service.counts("  "));
    }

    @Test
    void anEmptyRegistryCountsZeroEverywhere() {
        assertEquals(new StatusCounts(0, 0, 0, 0), service.counts(null));
    }
}
