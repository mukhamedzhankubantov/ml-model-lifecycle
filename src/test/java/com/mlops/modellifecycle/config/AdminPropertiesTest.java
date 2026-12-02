package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("dev")
class AdminPropertiesTest {

    @Autowired
    AdminProperties admin;

    @Test
    void devProfileProvidesTheOneAdminAccount() {
        assertEquals("admin", admin.username());
        assertEquals("admin-dev", admin.password());
    }

    @Test
    void blankUsernameFails() {
        assertThrows(IllegalArgumentException.class, () -> new AdminProperties(" ", "long-password"));
    }

    @Test
    void missingPasswordFails() {
        assertThrows(IllegalArgumentException.class, () -> new AdminProperties("admin", null));
    }

    @Test
    void shortPasswordFails() {
        assertThrows(IllegalArgumentException.class, () -> new AdminProperties("admin", "short"));
    }

    @Test
    void eightCharacterPasswordIsAccepted() {
        assertDoesNotThrow(() -> new AdminProperties("admin", "12345678"));
    }

    @Test
    void toStringHidesThePassword() {
        assertFalse(new AdminProperties("admin", "long-password").toString().contains("long-password"));
    }
}
