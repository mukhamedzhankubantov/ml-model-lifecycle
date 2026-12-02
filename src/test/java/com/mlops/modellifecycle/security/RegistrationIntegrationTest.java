package com.mlops.modellifecycle.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class RegistrationIntegrationTest {

    private static final String PASSWORD = "user-password";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtDecoder decoder;

    private final List<String> created = new ArrayList<>();

    @AfterEach
    void removeTestUsers() {
        for (String name : created) {
            jdbc.update("DELETE FROM app_user WHERE lower(username) = lower(?) AND role = 'USER'", name);
        }
    }

    private String newName() {
        String name = "reg-" + UUID.randomUUID().toString().substring(0, 8);
        created.add(name);
        return name;
    }

    private ResultActions register(String json) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions register(String name, String password) throws Exception {
        return register("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(name, password));
    }

    private String loginToken(String name, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(name, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private int countOf(String role) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role = ?", Integer.class, role);
        return n == null ? 0 : n;
    }

    @Test
    void thereIsExactlyOneAdminAfterStartup() {
        assertEquals(1, countOf("ADMIN"));
    }

    @Test
    void adminLogsInWithTheConfiguredAccountAndHasTheAdminRole() throws Exception {
        String token = loginToken("admin", "admin-dev");

        assertEquals(java.util.List.of("ADMIN"), decoder.decode(token).getClaimAsStringList("roles"));
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_ADMIN"));
    }

    @Test
    void registeredAccountIsAUserAndCanLogIn() throws Exception {
        String name = newName();

        register(name, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(name))
                .andExpect(jsonPath("$.role").value("USER"));

        String token = loginToken(name, PASSWORD);
        assertEquals(java.util.List.of("USER"), decoder.decode(token).getClaimAsStringList("roles"));
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_USER"))
                .andExpect(jsonPath("$.authorities.length()").value(1));
    }

    @Test
    void askingForTheAdminRoleInTheBodyStillGivesAUser() throws Exception {
        String name = newName();

        register("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"ADMIN\",\"roles\":[\"ADMIN\"]}"
                .formatted(name, PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));

        assertEquals(java.util.List.of("USER"),
                decoder.decode(loginToken(name, PASSWORD)).getClaimAsStringList("roles"));
        assertEquals(1, countOf("ADMIN"));
    }

    @Test
    void passwordIsStoredHashedNotPlain() throws Exception {
        String name = newName();
        register(name, PASSWORD).andExpect(status().isCreated());

        String stored = jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE username = ?", String.class, name);

        org.junit.jupiter.api.Assertions.assertTrue(stored.startsWith("{bcrypt}"));
        org.junit.jupiter.api.Assertions.assertFalse(stored.contains(PASSWORD));
    }

    @Test
    void sameUsernameTwiceIs409EvenWithDifferentCase() throws Exception {
        String name = newName();
        register(name, PASSWORD).andExpect(status().isCreated());

        register(name, PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"));
        register(name.toUpperCase(), PASSWORD)
                .andExpect(status().isConflict());
    }

    @Test
    void theAdminUsernameCannotBeRegistered() throws Exception {
        register("admin", PASSWORD).andExpect(status().isConflict());
        register("ADMIN", PASSWORD).andExpect(status().isConflict());

        assertEquals(1, countOf("ADMIN"));
    }

    @Test
    void theDatabaseItselfRefusesASecondAdmin() {
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("INSERT INTO app_user (username, password_hash, role) VALUES (?, ?, 'ADMIN')",
                        "second-admin-" + UUID.randomUUID(), "{noop}x"));
        assertEquals(1, countOf("ADMIN"));
    }

    @Test
    void registeredUserCannotPromoteButCanReadTheApi() throws Exception {
        String name = newName();
        register(name, PASSWORD).andExpect(status().isCreated());
        String token = loginToken(name, PASSWORD);

        mvc.perform(post("/api/v1/models/" + UUID.randomUUID() + "/promote")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/models/" + UUID.randomUUID()).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }
}
