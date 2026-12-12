package com.mlops.modellifecycle.security;

import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.handler.MeController;
import com.mlops.modellifecycle.handler.ModelController;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The real filter chain, with a mocked service: 401 with no token, 403 for the scientist on the locked verb,
 * and the lead's call reaching the service. No addFilters = false.
 */
@WebMvcTest({ModelController.class, MeController.class})
@ContextConfiguration(classes = MlModelLifecycleApplication.class)
@Import(SecurityConfig.class)
class SecurityRulesTest {

    private static final String MODELS = "/api/v1/models";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ModelRegistrationService registration;

    @MockitoBean
    ModelEvaluationService evaluation;

    @MockitoBean
    ModelPromotionService promotion;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static RequestPostProcessor scientist() {
        return jwt().jwt(j -> j.subject("scientist"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.SCIENTIST));
    }

    private static RequestPostProcessor lead() {
        return jwt().jwt(j -> j.subject("lead"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.LEAD));
    }

    private static String promotePath() {
        return MODELS + "/" + UUID.randomUUID() + "/promote";
    }

    @Test
    void readWithNoTokenIs401AndTheServiceIsNotCalled() throws Exception {
        mvc.perform(get(MODELS + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        verifyNoInteractions(registration);
    }

    @Test
    void createWithNoTokenIs401() throws Exception {
        mvc.perform(post(MODELS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(registration);
    }

    @Test
    void meWithNoTokenIs401() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIs401WithTheSameBody() throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("bad signature"));

        mvc.perform(get(MODELS + "/" + UUID.randomUUID()).header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        verifyNoInteractions(registration);
    }

    @Test
    void scientistOnTheLockedVerbIs403AndNeverReachesTheService() throws Exception {
        mvc.perform(post(promotePath()).with(scientist()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"));

        verifyNoInteractions(promotion);
    }

    @Test
    void promoteWithNoTokenIs401NotCalled() throws Exception {
        mvc.perform(post(promotePath())).andExpect(status().isUnauthorized());

        verifyNoInteractions(promotion);
    }

    @Test
    void leadOnTheLockedVerbReachesTheServiceWithHisOwnName() throws Exception {
        ModelId id = ModelId.newId();
        when(promotion.promote(any(), anyString())).thenReturn(
                new ModelItem(id, new ModelKey("ML-17"), "Churn model", ModelStatus.PRODUCTION, 0.91, Instant.now()));

        mvc.perform(post(MODELS + "/" + id.value() + "/promote").with(lead())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actor\":\"someone-else\",\"role\":\"LEAD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));

        verify(promotion).promote(id, "lead");
    }

    @Test
    void scientistMayCreateReadAndEvaluate() throws Exception {
        ModelId id = ModelId.newId();
        ModelItem draft = new ModelItem(id, new ModelKey("ML-17"), "Churn model", ModelStatus.DRAFT, null, Instant.now());
        when(registration.register(any(), anyString())).thenReturn(draft);
        when(registration.get(id)).thenReturn(draft);
        when(evaluation.evaluate(any(), org.mockito.ArgumentMatchers.anyDouble())).thenReturn(draft);

        mvc.perform(post(MODELS).with(scientist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get(MODELS + "/" + id.value()).with(scientist())).andExpect(status().isOk());
        mvc.perform(post(MODELS + "/" + id.value() + "/evaluate").with(scientist())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accuracy\":0.9}"))
                .andExpect(status().isOk());
    }

    @Test
    void meShowsTheUsernameAndTheAuthorities() throws Exception {
        mvc.perform(get("/api/me").with(scientist()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("scientist"))
                .andExpect(jsonPath("$.authorities", hasItem("ROLE_SCIENTIST")));
    }

    @Test
    void everyOtherUrlIsDeniedEvenWithAToken() throws Exception {
        mvc.perform(get("/internal/anything").with(lead())).andExpect(status().isForbidden());
        mvc.perform(get("/internal/anything")).andExpect(status().isUnauthorized());
    }

    @Test
    void errorBodyEchoesTheCorrelationIdOrMintsOne() throws Exception {
        mvc.perform(get("/api/me").header("X-Correlation-Id", "trace-401"))
                .andExpect(jsonPath("$.correlationId").value("trace-401"));

        mvc.perform(get("/api/me"))
                .andExpect(jsonPath("$.correlationId").value(matchesPattern("[0-9a-f-]{36}")));
    }
}
