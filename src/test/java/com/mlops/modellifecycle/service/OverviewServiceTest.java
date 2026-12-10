package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.Overview;
import com.mlops.modellifecycle.domain.StatusCounts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class OverviewServiceTest {

    @Autowired
    OverviewService service;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
    }

    private UUID model(String key, String name, String status, String algorithm, String framework,
                       Double accuracy, Double f1) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ml_model (id, business_key, status, name, algorithm, framework, accuracy, f1_score)
                VALUES (?, ?, ?, ?, ?, ?, ?::double precision, ?::double precision)
                """, id, key, status, name, algorithm, framework, accuracy, f1);
        return id;
    }

    private void step(UUID model, Instant at) {
        jdbc.update("""
                INSERT INTO model_event (model_id, event_type, from_status, to_status, actor, created_at)
                VALUES (?, 'REGISTERED', NULL, 'DRAFT', 'aigerim', ?)
                """, model, Timestamp.from(at));
    }

    private static Instant utcMidnightDaysAgo(int days) {
        return Instant.now().truncatedTo(ChronoUnit.DAYS).minus(days, ChronoUnit.DAYS);
    }

    @Test
    void anEmptyRegistryGivesZerosAndEmptyLists() {
        Overview overview = service.overview(0);

        assertEquals(new StatusCounts(0, 0, 0, 0), overview.counts());
        assertNull(overview.averageProductionAccuracy());
        assertTrue(overview.frameworks().isEmpty());
        assertTrue(overview.algorithms().isEmpty());
        assertTrue(overview.bestByF1().isEmpty());
        assertTrue(overview.productionByAccuracy().isEmpty());
        assertTrue(overview.stepsPerDay().isEmpty());
    }

    @Test
    void countsCoverAllModels() {
        model("O-1", "a", "DRAFT", null, null, null, null);
        model("O-2", "b", "EVALUATED", null, null, null, null);
        model("O-3", "c", "PRODUCTION", null, null, 0.9, null);
        model("O-4", "d", "REJECTED", null, null, null, null);

        assertEquals(new StatusCounts(1, 1, 1, 1), service.overview(0).counts());
    }

    @Test
    void theAverageAccuracyCountsOnlyModelsInProductionThatHaveOne() {
        model("A-1", "live1", "PRODUCTION", null, null, 0.80, null);
        model("A-2", "live2", "PRODUCTION", null, null, 0.90, null);
        model("A-3", "live3", "PRODUCTION", null, null, null, null);
        model("A-4", "old", "REJECTED", null, null, 0.10, null);

        assertEquals(0.85, service.overview(0).averageProductionAccuracy(), 1e-9);
    }

    @Test
    void frameworksAreCountedBiggestFirstAndAMissingOneIsNotSet() {
        model("F-1", "a", "DRAFT", null, "PyTorch", null, null);
        model("F-2", "b", "DRAFT", null, "PyTorch", null, null);
        model("F-3", "c", "DRAFT", null, "XGBoost", null, null);
        model("F-4", "d", "DRAFT", null, null, null, null);
        model("F-5", "e", "DRAFT", null, "   ", null, null);

        List<Overview.Count> frameworks = service.overview(0).frameworks();

        assertEquals(List.of(new Overview.Count("Not set", 2), new Overview.Count("PyTorch", 2),
                new Overview.Count("XGBoost", 1)), frameworks);
    }

    @Test
    void onlyTheSixBiggestAlgorithmsAreListed() {
        for (int i = 1; i <= 9; i++) {
            for (int copy = 0; copy < i; copy++) {
                model("G-" + i + "-" + copy, "m", "DRAFT", "Algo " + i, null, null, null);
            }
        }

        List<Overview.Count> algorithms = service.overview(0).algorithms();

        assertEquals(OverviewService.TOP, algorithms.size());
        assertEquals("Algo 9", algorithms.get(0).label());
        assertEquals(9, algorithms.get(0).count());
        assertEquals("Algo 4", algorithms.get(5).label());
    }

    @Test
    void bestByF1RanksTheFiveHighestAndSkipsUnmeasuredModels() {
        for (int i = 1; i <= 7; i++) {
            model("B-" + i, "m" + i, "DRAFT", null, null, null, 0.5 + i / 20.0);
        }
        model("B-none", "unmeasured", "DRAFT", null, null, null, null);

        List<Overview.Ranked> best = service.overview(0).bestByF1();

        assertEquals(5, best.size());
        assertEquals("m7", best.get(0).name());
        assertEquals(0.85, best.get(0).value(), 1e-9);
        assertEquals("m3", best.get(4).name());
        assertEquals("1.0.0", best.get(0).version());
    }

    @Test
    void productionByAccuracyHoldsOnlyLiveModelsBestFirst() {
        model("L-1", "live low", "PRODUCTION", null, null, 0.82, null);
        model("L-2", "live high", "PRODUCTION", null, null, 0.96, null);
        model("L-3", "not live", "EVALUATED", null, null, 0.99, null);

        List<Overview.Ranked> live = service.overview(0).productionByAccuracy();

        assertEquals(List.of("live high", "live low"), live.stream().map(Overview.Ranked::name).toList());
    }

    @Test
    void stepsAreCountedPerDayAndQuietDaysAreLeftOut() {
        UUID id = model("S-1", "a", "DRAFT", null, null, null, null);
        Instant twoDaysAgo = utcMidnightDaysAgo(2).plus(10, ChronoUnit.HOURS);
        step(id, twoDaysAgo);
        step(id, twoDaysAgo.plus(1, ChronoUnit.HOURS));
        step(id, utcMidnightDaysAgo(5).plus(3, ChronoUnit.HOURS));

        List<Overview.Day> days = service.overview(0).stepsPerDay();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        assertEquals(List.of(new Overview.Day(today.minusDays(5), 1), new Overview.Day(today.minusDays(2), 2)), days);
    }

    @Test
    void theViewersOffsetDecidesWhereADayEnds() {
        UUID id = model("S-2", "a", "DRAFT", null, null, null, null);
        step(id, utcMidnightDaysAgo(3).plus(23, ChronoUnit.HOURS).plus(30, ChronoUnit.MINUTES));
        LocalDate utcDay = LocalDate.now(ZoneOffset.UTC).minusDays(3);

        assertEquals(List.of(new Overview.Day(utcDay, 1)), service.overview(0).stepsPerDay());
        assertEquals(List.of(new Overview.Day(utcDay.plusDays(1), 1)), service.overview(300).stepsPerDay());
        assertEquals(List.of(new Overview.Day(utcDay, 1)), service.overview(-300).stepsPerDay());
    }

    @Test
    void stepsOlderThanTheWindowAreNotCounted() {
        UUID id = model("S-3", "a", "DRAFT", null, null, null, null);
        step(id, Instant.now().minus(40, ChronoUnit.DAYS));

        assertTrue(service.overview(0).stepsPerDay().isEmpty());
    }

    @Test
    void anAbsurdOffsetIsKeptWithinADayAndAHalfAndDoesNotFail() {
        UUID id = model("S-4", "a", "DRAFT", null, null, null, null);
        step(id, Instant.now());

        assertDoesNotThrow(() -> service.overview(Integer.MAX_VALUE));
        assertDoesNotThrow(() -> service.overview(Integer.MIN_VALUE));
        assertEquals(1, service.overview(Integer.MAX_VALUE).stepsPerDay().size());
    }
}
