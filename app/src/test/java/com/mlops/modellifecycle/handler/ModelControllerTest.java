package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.MlModelLifecycleApplication;
import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.DuplicateModel;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 201, 400, 404 and 409, plus the downstream and the unexpected cases. The services are mocks: no database. */
@WebMvcTest(ModelController.class)
@ContextConfiguration(classes = MlModelLifecycleApplication.class)
@Import(SecurityConfig.class)
class ModelControllerTest {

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

    private static ModelItem item(ModelId id, ModelStatus status, Double accuracy) {
        return new ModelItem(id, new ModelKey("ML-17"), "Churn model", status, accuracy, Instant.now());
    }

    @Test
    void createIs201WithLocationAndTheModel() throws Exception {
        ModelId id = ModelId.newId();
        when(registration.register(any(), anyString())).thenReturn(item(id, ModelStatus.DRAFT, null));

        mvc.perform(post(MODELS).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith(MODELS + "/" + id.value())))
                .andExpect(jsonPath("$.id").value(id.value().toString()))
                .andExpect(jsonPath("$.businessKey").value("ML-17"))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void blankNameIs400AndTheMessageNamesTheField() throws Exception {
        mvc.perform(post(MODELS).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message", containsString("name")));
    }

    @Test
    void bodyThatIsNotJsonIs400() throws Exception {
        mvc.perform(post(MODELS).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
    }

    @Test
    void getUnknownIdIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(registration.get(new ModelId(id))).thenThrow(new ModelNotFound(new ModelId(id)));

        mvc.perform(get(MODELS + "/" + id).with(scientist()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void getReturnsTheModelByItsUuid() throws Exception {
        ModelId id = ModelId.newId();
        when(registration.get(id)).thenReturn(item(id, ModelStatus.EVALUATED, 0.91));

        mvc.perform(get(MODELS + "/" + id.value()).with(scientist()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"))
                .andExpect(jsonPath("$.accuracy").value(0.91));
    }

    @Test
    void pathIdThatIsNotAUuidIs400() throws Exception {
        mvc.perform(get(MODELS + "/ML-17").with(scientist()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
    }

    @Test
    void secondCreateOfTheSameKeyIs409Duplicate() throws Exception {
        when(registration.register(any(), anyString())).thenThrow(new DuplicateModel("ML-17"));

        mvc.perform(post(MODELS).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void evaluateReturnsTheEvaluatedModel() throws Exception {
        ModelId id = ModelId.newId();
        when(evaluation.evaluate(any(), anyDouble())).thenReturn(item(id, ModelStatus.EVALUATED, 0.91));

        mvc.perform(post(MODELS + "/" + id.value() + "/evaluate").with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"));
    }

    @Test
    void evaluateWithAccuracyAboveOneIs400() throws Exception {
        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/evaluate").with(scientist())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":1.5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("accuracy")));
    }

    @Test
    void promoteTheActorIsTheTokenSubject() throws Exception {
        ModelId id = ModelId.newId();
        when(promotion.promote(any(), anyString())).thenReturn(item(id, ModelStatus.PRODUCTION, 0.91));

        mvc.perform(post(MODELS + "/" + id.value() + "/promote").with(lead()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));

        org.mockito.Mockito.verify(promotion).promote(id, "lead");
    }

    @Test
    void forbiddenMoveIs409PolicyViolation() throws Exception {
        when(promotion.promote(any(), anyString())).thenThrow(new PolicyViolation("a DRAFT model has no accuracy"));

        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/promote").with(lead()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));
    }

    @Test
    void downstreamTimeoutIs503() throws Exception {
        when(promotion.promote(any(), anyString())).thenThrow(new DownstreamUnavailable("downstream timeout"));

        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/promote").with(lead()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"));
    }

    @Test
    void downstreamFourXxIs422() throws Exception {
        when(promotion.promote(any(), anyString())).thenThrow(new DownstreamRejected("downstream 404"));

        mvc.perform(post(MODELS + "/" + UUID.randomUUID() + "/promote").with(lead()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("downstream rejected the request"));
    }

    @Test
    void anUnmappedBugIs500InternalWithTheSameShapeAndNoDetail() throws Exception {
        when(registration.get(any())).thenThrow(new IllegalArgumentException("secret detail at Foo.java:12"));

        mvc.perform(get(MODELS + "/" + UUID.randomUUID()).with(scientist()).header("X-Correlation-Id", "trace-500"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.message").value("unexpected error"))
                .andExpect(jsonPath("$.correlationId").value("trace-500"))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(not(containsString("secret detail"))))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(not(containsString("IllegalArgumentException"))));
    }

    @Test
    void thereIsNoListNoPutNoPatchNoDelete() throws Exception {
        mvc.perform(get(MODELS).with(scientist())).andExpect(status().isMethodNotAllowed());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put(MODELS + "/" + UUID.randomUUID()).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch(MODELS + "/" + UUID.randomUUID()).with(scientist())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete(MODELS + "/" + UUID.randomUUID()).with(scientist()))
                .andExpect(status().isMethodNotAllowed());
    }
}
