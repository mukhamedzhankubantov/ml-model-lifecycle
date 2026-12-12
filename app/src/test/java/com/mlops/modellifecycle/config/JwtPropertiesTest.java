package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtPropertiesTest {

    @Test
    void aSecretShorterThan32CharactersStopsTheBoot() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtProperties("too-short", "ml-model-lifecycle", Duration.ofMinutes(15)));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtProperties(null, "ml-model-lifecycle", Duration.ofMinutes(15)));
    }

    @Test
    void aLongSecretIsAccepted() {
        assertDoesNotThrow(() -> new JwtProperties("0123456789abcdef0123456789abcdef", "ml-model-lifecycle",
                Duration.ofMinutes(15)));
    }

    @Test
    void theLifetimeMustBePositive() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtProperties("0123456789abcdef0123456789abcdef", "ml-model-lifecycle", Duration.ZERO));
    }
}
