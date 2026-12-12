package com.mlops.modellifecycle.security;

import com.jayway.jsonpath.JsonPath;
import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.persistence.ModelJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole path with the real filter chain, the real dev users and a real database. Only the registry is mocked. */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
@AutoConfigureMockMvc
class PromoteEndToEndTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ModelJpaRepository models;

    @MockitoBean
    ModelRegistryPort registry;

    @BeforeEach
    void cleanRows() {
        jdbc.update("DELETE FROM ml_model");
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private String createEvaluated(String token, String key, double accuracy) throws Exception {
        MvcResult created = mvc.perform(post("/api/v1/models").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"" + key + "\",\"name\":\"Churn model\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/models/" + id + "/evaluate").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accuracy\":" + accuracy + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"));
        return id;
    }

    private String statusInDatabase(String id) {
        return jdbc.queryForObject("SELECT status FROM ml_model WHERE id = ?", String.class, UUID.fromString(id));
    }

    @Test
    void loginReturnsABearerTokenThatLivesFifteenMinutes() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"scientist\",\"password\":\"scientist-dev\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void unknownUserAndWrongPasswordGiveTheSame401() throws Exception {
        for (String body : new String[]{
                "{\"username\":\"scientist\",\"password\":\"wrong-password\"}",
                "{\"username\":\"nobody\",\"password\":\"whatever-it-is\"}"}) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.message").value("bad username or password"));
        }
    }

    @Test
    void meShowsTheUserAndTheRoleFromTheToken() throws Exception {
        String token = login("lead", "lead-dev");

        mvc.perform(get("/api/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("lead"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_LEAD"));
    }

    @Test
    void scientistIs403OnPromoteAndTheRowStaysThenLeadPromotesOnce() throws Exception {
        String scientist = login("scientist", "scientist-dev");
        String lead = login("lead", "lead-dev");
        String id = createEvaluated(scientist, "ML-17", 0.91);

        mvc.perform(post("/api/v1/models/" + id + "/promote").header("Authorization", bearer(scientist)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"));
        assertEquals("EVALUATED", statusInDatabase(id));
        verify(registry, never()).publish(any());

        mvc.perform(post("/api/v1/models/" + id + "/promote").header("Authorization", bearer(lead)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));
        assertEquals("PRODUCTION", statusInDatabase(id));

        mvc.perform(post("/api/v1/models/" + id + "/promote").header("Authorization", bearer(lead)))
                .andExpect(status().isOk());
        verify(registry, times(1)).publish(any());
    }

    @Test
    void registryTimeoutIs503AndTheRowIsNotPromoted() throws Exception {
        String scientist = login("scientist", "scientist-dev");
        String lead = login("lead", "lead-dev");
        String id = createEvaluated(scientist, "ML-18", 0.91);
        doThrow(new DownstreamUnavailable("timeout")).when(registry).publish(any());

        mvc.perform(post("/api/v1/models/" + id + "/promote").header("Authorization", bearer(lead)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"));

        assertEquals("EVALUATED", statusInDatabase(id));
        verify(registry, times(1)).publish(any());
    }

    @Test
    void lowAccuracyIs409AndTheRegistryIsNeverCalled() throws Exception {
        String scientist = login("scientist", "scientist-dev");
        String lead = login("lead", "lead-dev");
        String id = createEvaluated(scientist, "ML-19", 0.50);

        mvc.perform(post("/api/v1/models/" + id + "/promote").header("Authorization", bearer(lead)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));

        assertEquals("EVALUATED", statusInDatabase(id));
        verify(registry, never()).publish(any());
    }

    @Test
    void theSameBusinessKeyTwiceIsOneRowAnd409() throws Exception {
        String token = login("scientist", "scientist-dev");
        String body = "{\"businessKey\":\"ML-DUP\",\"name\":\"Churn model\"}";

        mvc.perform(post("/api/v1/models").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/models").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));

        assertEquals(1, models.countByBusinessKey("ML-DUP"));
        verify(registry, never()).publish(any());
    }

    @Test
    void withoutATokenEveryApiCallIs401AsAfterLogout() throws Exception {
        mvc.perform(get("/api/v1/models/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));
    }

    @Test
    void thePageIsOpenWithoutAToken() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());

        MvcResult result = mvc.perform(get("/index.html")).andExpect(status().isOk()).andReturn();
        String html = result.getResponse().getContentAsString();
        assertTrue(html.contains("ML Model Lifecycle"));
        assertTrue(html.contains("type=\"password\""));
        assertTrue(html.contains("scientist-dev") && html.contains("dev only"));
        assertFalse(html.contains("Please sign in"));

        String script = mvc.perform(get("/app.js")).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertFalse(script.contains("localStorage") || script.contains("sessionStorage"));
        assertTrue(script.contains("X-Correlation-Id"));
    }
}
