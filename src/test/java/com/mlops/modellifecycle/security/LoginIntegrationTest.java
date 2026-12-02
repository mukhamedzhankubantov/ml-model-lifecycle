package com.mlops.modellifecycle.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class LoginIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserDetailsService users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    org.springframework.security.oauth2.jwt.JwtDecoder decoder;

    private MvcResult login(String user, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, password)))
                .andReturn();
    }

    private String registered;

    @AfterEach
    void removeTestUser() {
        if (registered != null) {
            jdbc.update("DELETE FROM app_user WHERE username = ? AND role = 'USER'", registered);
        }
    }

    private String register() throws Exception {
        registered = "login-" + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"user-password\"}".formatted(registered)))
                .andExpect(status().isCreated());
        return registered;
    }

    @Test
    void passwordsAreStoredAsBcryptHashes() throws Exception {
        for (String name : new String[]{"admin", register()}) {
            UserDetails user = users.loadUserByUsername(name);
            assertTrue(user.getPassword().startsWith("{bcrypt}"), name + " must be hashed");
        }
    }

    @Test
    void registeredUserLogsInAndTokenOpensTheApi() throws Exception {
        MvcResult result = login(register(), "user-password");
        assertEquals(200, result.getResponse().getStatus());

        String body = result.getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.accessToken");
        assertEquals(900, (int) com.jayway.jsonpath.JsonPath.read(body, "$.expiresIn"));

        mvc.perform(get("/api/v1/models/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void tokenFromARealLoginCarriesOnlyTheRoleName() throws Exception {
        String name = register();
        String body = login(name, "user-password").getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.accessToken");

        var jwt = decoder.decode(token);

        assertEquals(name, jwt.getSubject());
        assertEquals(java.util.List.of("USER"), jwt.getClaimAsStringList("roles"));
    }

    @Test
    void meShowsTheAdminRoleThatTheIssuedTokenCarries() throws Exception {
        String body = login("admin", "admin-dev").getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(body, "$.accessToken");

        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.authorities.length()").value(1));
    }

    @Test
    void forgedTokenOnMeIs401() throws Exception {
        mvc.perform(get("/api/me").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void unknownUserAndWrongPasswordGetTheSameAnswer() throws Exception {
        MvcResult unknown = login("nobody", "whatever");
        MvcResult wrong = login("admin", "wrong-password");

        assertEquals(401, unknown.getResponse().getStatus());
        assertEquals(401, wrong.getResponse().getStatus());
        for (MvcResult r : new MvcResult[]{unknown, wrong}) {
            String body = r.getResponse().getContentAsString();
            assertEquals("UNAUTHENTICATED", com.jayway.jsonpath.JsonPath.read(body, "$.code"));
            assertEquals("bad username or password", com.jayway.jsonpath.JsonPath.read(body, "$.message"));
        }
    }

    @Test
    void noTokenOnTheApiIs401() throws Exception {
        mvc.perform(get("/api/v1/models/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("valid token required"));
    }
}
