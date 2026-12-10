package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.UserSummary;
import com.mlops.modellifecycle.persistence.UserJdbc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class UserDirectoryServiceTest {

    private static final String TEST_USERS = "%.dirtest";

    @Autowired
    UserDirectoryService directory;

    @Autowired
    ModelRegistrationService registration;

    @Autowired
    ModelEvaluationService evaluation;

    @Autowired
    UserJdbc users;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ModelRegistryPort registry;

    @BeforeEach
    void cleanDatabase() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
        jdbc.update("DELETE FROM app_user WHERE username LIKE ?", TEST_USERS);
    }

    @AfterEach
    void removeTestUsers() {
        jdbc.update("DELETE FROM app_user WHERE username LIKE ?", TEST_USERS);
    }

    private ModelItem register(String key, String owner) {
        return registration.register(ModelId.newId(), new ModelKey(key), "Model " + key,
                new ModelDetails("", null, null, null), owner);
    }

    private UserSummary summaryOf(String username) {
        return directory.list().stream()
                .filter(u -> u.username().equals(username))
                .findFirst().orElseThrow();
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void countsTheModelsAndStepsOfEachAccount() {
        users.insert("carol.dirtest", "hash", "USER");
        users.insert("dave.dirtest", "hash", "USER");
        register("U-1", "carol.dirtest");
        register("U-2", "carol.dirtest");
        ModelItem daves = register("U-3", "dave.dirtest");
        evaluation.evaluate(daves.id(), "dave.dirtest");

        UserSummary carol = summaryOf("carol.dirtest");
        UserSummary dave = summaryOf("dave.dirtest");

        assertEquals("USER", carol.role());
        assertEquals(2, carol.models());
        assertEquals(2, carol.steps());
        assertNotNull(carol.lastActiveAt());
        assertEquals(1, dave.models());
        assertEquals(2, dave.steps());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void anAccountThatDidNothingHasZerosAndNoLastActivity() {
        users.insert("erin.dirtest", "hash", "USER");

        UserSummary erin = summaryOf("erin.dirtest");

        assertEquals(0, erin.models());
        assertEquals(0, erin.steps());
        assertNull(erin.lastActiveAt());
        assertNotNull(erin.createdAt());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void ownerNamesMatchWhateverTheLetterCase() {
        users.insert("Frank.dirtest", "hash", "USER");
        register("U-4", "frank.DIRTEST");

        assertEquals(1, summaryOf("Frank.dirtest").models());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void theAdminComesFirst() {
        users.insert("gina.dirtest", "hash", "USER");

        List<UserSummary> all = directory.list();

        assertTrue(all.stream().anyMatch(u -> u.role().equals("ADMIN")));
        assertEquals("ADMIN", all.get(0).role());
    }

    @Test
    @WithMockUser(username = "carol.dirtest", roles = "USER")
    void anOrdinaryUserIsRefusedByTheMethodRule() {
        assertThrows(AccessDeniedException.class, () -> directory.list());
    }

    @Test
    void anonymousCallIsRefused() {
        assertThrows(AuthenticationException.class, () -> directory.list());
    }
}
