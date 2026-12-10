package com.mlops.modellifecycle.security;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.handler.MeController;
import com.mlops.modellifecycle.handler.ModelController;
import com.mlops.modellifecycle.service.ModelDraftService;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import com.mlops.modellifecycle.service.ModelRejectionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ModelController.class, MeController.class})
@Import(SecurityConfig.class)
class SecurityRulesTest {

    private static final String MODELS = "/api/v1/models";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ModelRegistrationService registration;

    @MockitoBean
    ModelPromotionService promotion;

    @MockitoBean
    ModelEvaluationService evaluation;

    @MockitoBean
    ModelRejectionService rejection;

    @MockitoBean
    ModelDraftService drafts;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static RequestPostProcessor ordinaryUser() {
        return jwt().jwt(j -> j.subject("user"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.USER));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.ADMIN));
    }

    private static String promotePath() {
        return MODELS + "/" + UUID.randomUUID() + "/promote";
    }

    @Test
    void readWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(get(MODELS + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        verifyNoInteractions(registration);
    }

    @Test
    void createWithNoTokenIs401NotCreated() throws Exception {
        mvc.perform(post(MODELS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(registration);
    }

    @Test
    void promoteWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(promotePath())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(promotion);
    }

    @Test
    void meWithNoTokenIs401() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIs401WithTheSameBody() throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("bad signature"));

        mvc.perform(get(MODELS + "/" + UUID.randomUUID())
                        .header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        verifyNoInteractions(registration);
    }

    @Test
    void errorBodyEchoesTheCorrelationIdOrMintsOne() throws Exception {
        mvc.perform(get("/api/me").header("X-Correlation-Id", "trace-401"))
                .andExpect(jsonPath("$.correlationId").value("trace-401"));

        mvc.perform(get("/api/me"))
                .andExpect(jsonPath("$.correlationId").value(matchesPattern("[0-9a-f-]{36}")));
    }

    @Test
    void juniorOnPromoteIs403AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(promotePath())
                        .with(ordinaryUser())
                        .header("X-Correlation-Id", "trace-403")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"))
                .andExpect(jsonPath("$.correlationId").value("trace-403"));

        verifyNoInteractions(promotion);
    }

    @Test
    void juniorCannotPromoteByPuttingARoleInTheBody() throws Exception {
        mvc.perform(post(promotePath())
                        .with(ordinaryUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91,\"role\":\"ADMIN\",\"actor\":\"admin\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(promotion);
    }

    @Test
    void seniorOnPromoteSucceedsAndServiceIsCalledWithTheTokenName() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(promotion.promote(any(ModelId.class), anyString(), anyDouble()))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.PRODUCTION, "Churn model"));

        mvc.perform(post(MODELS + "/" + uuid + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));

        verify(promotion).promote(new ModelId(uuid), "admin", 0.91);
    }

    @Test
    void evaluateWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/evaluate"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(evaluation);
    }

    @Test
    void juniorMayEvaluate() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(evaluation.evaluate(any(ModelId.class), anyString(), any(ModelMetrics.class)))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.EVALUATED, "Churn model"));

        mvc.perform(post(MODELS + "/" + uuid + "/evaluate").with(ordinaryUser()))
                .andExpect(status().isOk());
    }

    @Test
    void juniorMayCreate() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(registration.register(any(ModelId.class), any(ModelKey.class), anyString(), any(ModelDetails.class), anyString()))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.DRAFT, "Churn model"));

        mvc.perform(post(MODELS)
                        .with(ordinaryUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void seniorMayRead() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(registration.get(any(ModelId.class)))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.DRAFT, "Churn model"));

        mvc.perform(get(MODELS + "/" + uuid).with(admin()))
                .andExpect(status().isOk());
    }

    @Test
    void meReturnsTheUsernameFromTheToken() throws Exception {
        mvc.perform(get("/api/me").with(ordinaryUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("user"));
    }

    @Test
    void unknownUrlWithATokenIs403() throws Exception {
        mvc.perform(get("/admin").with(admin()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void unknownUrlWithNoTokenIs401() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenWithoutAnyRoleIsRefusedOnTheApi() throws Exception {
        mvc.perform(get(MODELS + "/" + UUID.randomUUID())
                        .with(jwt().jwt(j -> j.subject("nobody"))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(registration);
    }

    @Test
    void pageAndSpringdocPathsAreOpenWithNoToken() throws Exception {
        for (String path : new String[]{"/", "/index.html", "/styles.css", "/app.js",
                "/img/logo.svg", "/img/empty.svg",
                "/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs"}) {
            int code = mvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertNotEquals(401, code, path + " must not ask for a token");
            assertNotEquals(403, code, path + " must not be forbidden");
        }
    }

    @Test
    void openingThePageDoesNotOpenTheApi() throws Exception {
        mvc.perform(get("/api/v1/models/" + UUID.randomUUID() + "/index.html"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/reject")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"No\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(rejection);
    }

    @Test
    void rejectByAnOrdinaryUserIs403AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/reject")
                        .with(ordinaryUser())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"No\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(rejection);
    }
}
