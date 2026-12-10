package com.mlops.modellifecycle.security;

import com.jayway.jsonpath.JsonPath;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class PromoteEndToEndTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ModelJdbc models;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ModelRegistryPort registry;

    private String registeredUser;

    @BeforeEach
    void cleanDatabase() throws IOException {
        jdbc.execute("DROP TABLE IF EXISTS model_event");
        jdbc.execute("DROP TABLE IF EXISTS ml_model");
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/schema.sql")));
        registeredUser = null;
    }

    @AfterEach
    void removeTestUser() {
        if (registeredUser != null) {
            jdbc.update("DELETE FROM app_user WHERE username = ? AND role = 'USER'", registeredUser);
        }
    }

    private String userToken() throws Exception {
        registeredUser = "e2e-" + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"user-password\"}".formatted(registeredUser)))
                .andExpect(status().isCreated());
        return tokenFor(registeredUser, "user-password");
    }

    private String tokenFor(String user, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ModelId insert(String key, ModelStatus status) {
        ModelId id = ModelId.newId();
        models.insert(id, new ModelKey(key), status, "Churn model");
        return id;
    }

    private ModelStatus statusOf(ModelId id) {
        return models.findById(id).orElseThrow().status();
    }

    private org.springframework.test.web.servlet.ResultActions promote(ModelId id, String token) throws Exception {
        var request = post("/api/v1/models/" + id.getValue() + "/promote")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accuracy\":0.91}");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request);
    }

    @Test
    void thePageFlowWorksWithRealTokens() throws Exception {
        String user = userToken();
        String admin = tokenFor("admin", "admin-dev");

        String created = mvc.perform(post("/api/v1/models")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-FLOW\",\"name\":\"Flow model\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mvc.perform(post("/api/v1/models/" + id + "/evaluate").header("Authorization", "Bearer " + user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"));

        mvc.perform(post("/api/v1/models/" + id + "/promote")
                        .header("Authorization", "Bearer " + user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/models/" + id)
                        .header("Authorization", "Bearer " + user))
                .andExpect(jsonPath("$.status").value("EVALUATED"));

        mvc.perform(post("/api/v1/models/" + id + "/promote")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));
    }

    @Test
    void noTokenIs401AndRowIsUnchanged() throws Exception {
        ModelId id = insert("ML-1", ModelStatus.EVALUATED);

        promote(id, null).andExpect(status().isUnauthorized());

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }

    @Test
    void userGets403AndRowIsUnchanged() throws Exception {
        ModelId id = insert("ML-2", ModelStatus.EVALUATED);

        promote(id, userToken())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"));

        assertEquals(ModelStatus.EVALUATED, statusOf(id));
    }

    @Test
    void adminPromotesAndTheStatusChanges() throws Exception {
        ModelId id = insert("ML-3", ModelStatus.EVALUATED);

        promote(id, tokenFor("admin", "admin-dev"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));

        assertEquals(ModelStatus.PRODUCTION, statusOf(id));
    }

    @Test
    void adminOnADraftModelGetsTheDomainErrorAndRowIsUnchanged() throws Exception {
        ModelId id = insert("ML-4", ModelStatus.DRAFT);

        promote(id, tokenFor("admin", "admin-dev"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));

        assertEquals(ModelStatus.DRAFT, statusOf(id));
    }
}
