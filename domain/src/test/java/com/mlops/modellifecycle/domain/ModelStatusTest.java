package com.mlops.modellifecycle.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelStatusTest {

    @ParameterizedTest
    @CsvSource({"DRAFT", "EVALUATED", "PRODUCTION"})
    void nameRoundTrips(String name) {
        assertEquals(name, ModelStatus.of(name).name());
    }

    @Test
    void unknownNameThrows() {
        assertThrows(IllegalArgumentException.class, () -> ModelStatus.of("ARCHIVED"));
        assertThrows(IllegalArgumentException.class, () -> ModelStatus.of(null));
    }

    @Test
    void aSwitchOverTheSealedTypeNeedsNoDefault() {
        ModelStatus status = ModelStatus.EVALUATED;
        String label = switch (status) {
            case ModelStatus.Draft d -> "draft";
            case ModelStatus.Evaluated e -> "evaluated";
            case ModelStatus.Production p -> "production";
        };
        assertEquals("evaluated", label);
    }
}
