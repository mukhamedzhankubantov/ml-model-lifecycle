package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.DownstreamRejected;
import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.DuplicateModel;
import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelPage;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelSort;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.NotOwner;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.domain.StatusCounts;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ModelController.class)
@Import(SecurityConfig.class)
class ModelControllerTest {

    private static final String BASE = "/api/v1/models";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ModelRegistrationService service;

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

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.ADMIN));
    }

    private static RequestPostProcessor user() {
        return jwt().jwt(j -> j.subject("user"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.USER));
    }

    @Test
    void noTokenReturns401AndServiceIsNotCalled() throws Exception {
        mvc.perform(get(BASE + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        verifyNoInteractions(service);
    }

    @Test
    void validBodyReturns201WithLocation() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(service.register(any(ModelId.class), any(ModelKey.class), eq("Churn model"), any(ModelDetails.class), anyString()))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.DRAFT, "Churn model"));

        mvc.perform(post(BASE)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn model\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith(BASE + "/" + uuid)))
                .andExpect(jsonPath("$.id").value(uuid.toString()))
                .andExpect(jsonPath("$.businessKey").value("ML-17"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.name").value("Churn model"));
    }

    @Test
    void blankNameReturns400AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(BASE)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("name")));

        verifyNoInteractions(service);
    }

    @Test
    void missingItemReturns404() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(service.get(any(ModelId.class))).thenThrow(new ModelNotFound(new ModelId(uuid)));

        mvc.perform(get(BASE + "/" + uuid).with(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void duplicateKeyReturns409() throws Exception {
        when(service.register(any(ModelId.class), any(ModelKey.class), any(String.class), any(ModelDetails.class), anyString()))
                .thenThrow(new DuplicateModel("ML-17"));

        mvc.perform(post(BASE)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"Churn again\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void businessKeyInPathReturns400() throws Exception {
        mvc.perform(get(BASE + "/ML-17").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("id must be a UUID"));

        verifyNoInteractions(service);
    }

    @Test
    void promoteUsesTheNameFromTheTokenAndIgnoresAnActorInTheBody() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(promotion.promote(any(ModelId.class), any(String.class), anyDouble()))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.PRODUCTION, "Churn model"));

        mvc.perform(post(BASE + "/" + uuid + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91,\"actor\":\"mallory\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRODUCTION"));

        verify(promotion).promote(new ModelId(uuid), "admin", 0.91);
    }

    @Test
    void evaluateUsesTheNameFromTheTokenAndReturnsTheNewStatus() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(evaluation.evaluate(any(ModelId.class), any(String.class), any(ModelMetrics.class)))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.EVALUATED, "Churn model"));

        mvc.perform(post(BASE + "/" + uuid + "/evaluate").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"));

        verify(evaluation).evaluate(new ModelId(uuid), "user", ModelMetrics.none());
    }

    @Test
    void evaluateRefusedByPolicyReturns409() throws Exception {
        when(evaluation.evaluate(any(ModelId.class), any(String.class), any(ModelMetrics.class)))
                .thenThrow(new PolicyViolation("Only a DRAFT model can be evaluated, this one is PRODUCTION!"));

        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/evaluate").with(user()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));
    }

    @Test
    void promoteRefusedByPolicyReturns409() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(promotion.promote(any(ModelId.class), any(String.class), anyDouble()))
                .thenThrow(new PolicyViolation("The DRAFT model must first pass through the EVALUATED stage!"));

        mvc.perform(post(BASE + "/" + uuid + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));
    }

    @Test
    void promoteWhenTheRegistryIsUnavailableReturns503() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(promotion.promote(any(ModelId.class), any(String.class), anyDouble()))
                .thenThrow(new DownstreamUnavailable("downstream 503"));

        mvc.perform(post(BASE + "/" + uuid + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM"))
                .andExpect(jsonPath("$.message").value("downstream unavailable"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void promoteWhenTheRegistryRejectsReturns422() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(promotion.promote(any(ModelId.class), any(String.class), anyDouble()))
                .thenThrow(new DownstreamRejected("downstream 400"));

        mvc.perform(post(BASE + "/" + uuid + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accuracy\":0.91}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOWNSTREAM_REJECTED"))
                .andExpect(jsonPath("$.message").value("downstream rejected the request"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void promoteWithoutAccuracyReturns400AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/promote")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("accuracy")));

        verifyNoInteractions(promotion);
    }

    @Test
    void correlationIdFromRequestComesBackOn400() throws Exception {
        mvc.perform(post(BASE)
                        .with(user())
                        .header("X-Correlation-Id", "abc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.correlationId").value("abc-123"));
    }

    @Test
    void registerWithDetailsPassesThemAndTheCallerToTheService() throws Exception {
        UUID uuid = UUID.randomUUID();
        ModelDetails details = new ModelDetails("Predicts churn", "Gradient boosting", "XGBoost", "2.1.0");
        when(service.register(any(ModelId.class), eq(new ModelKey("ML-17")), eq("Churn model"),
                eq(details), eq("user")))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"), ModelStatus.DRAFT,
                        "Churn model", details, "user", null, null,
                        Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-01T10:00:00Z")));

        mvc.perform(post(BASE)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"ML-17","name":"Churn model","description":"Predicts churn",
                                 "algorithm":"Gradient boosting","framework":"XGBoost","version":"2.1.0"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Predicts churn"))
                .andExpect(jsonPath("$.algorithm").value("Gradient boosting"))
                .andExpect(jsonPath("$.framework").value("XGBoost"))
                .andExpect(jsonPath("$.version").value("2.1.0"))
                .andExpect(jsonPath("$.owner").value("user"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-01T10:00:00Z"));
    }

    @Test
    void tooLongDescriptionReturns400() throws Exception {
        mvc.perform(post(BASE)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"ML-17\",\"name\":\"x\",\"description\":\"%s\"}"
                                .formatted("d".repeat(501))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("description")));

        verifyNoInteractions(service);
    }

    @Test
    void listReturnsEveryModelAndNeedsAToken() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());

        when(service.page(eq(ModelQuery.everything()), eq(0), eq(500))).thenReturn(new ModelPage(List.of(
                new ModelItem(new ModelId(UUID.randomUUID()), new ModelKey("ML-2"), ModelStatus.EVALUATED, "Second"),
                new ModelItem(new ModelId(UUID.randomUUID()), new ModelKey("ML-1"), ModelStatus.DRAFT, "First")), 2));

        mvc.perform(get(BASE).with(user()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Second"))
                .andExpect(jsonPath("$[1].status").value("DRAFT"));
    }

    @Test
    void listPassesThePageTheSizeTheFiltersAndTheOrderAndReportsTheTotal() throws Exception {
        ModelQuery wanted = new ModelQuery(ModelStatus.EVALUATED, "churn", "aigerim", ModelSort.NAME);
        when(service.page(eq(wanted), eq(2), eq(25))).thenReturn(new ModelPage(List.of(
                new ModelItem(new ModelId(UUID.randomUUID()), new ModelKey("ML-9"), ModelStatus.EVALUATED, "Churn")), 61));

        mvc.perform(get(BASE + "?page=2&size=25&status=EVALUATED&q=churn&owner=aigerim&sort=NAME").with(user()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "61"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Churn"));

        verify(service).page(wanted, 2, 25);
    }

    @Test
    void anUnknownStatusSortOrNumberIsA400AndNothingIsAsked() throws Exception {
        mvc.perform(get(BASE + "?status=ALMOST").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("status is not valid"));
        mvc.perform(get(BASE + "?sort=RANDOM").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("sort is not valid"));
        mvc.perform(get(BASE + "?size=many").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("size is not valid"));

        verifyNoInteractions(service);
    }

    @Test
    void statsNeedATokenAndCountEachStatus() throws Exception {
        mvc.perform(get(BASE + "/stats")).andExpect(status().isUnauthorized());

        when(service.counts(null)).thenReturn(new StatusCounts(5, 4, 3, 2));

        mvc.perform(get(BASE + "/stats").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(14))
                .andExpect(jsonPath("$.draft").value(5))
                .andExpect(jsonPath("$.evaluated").value(4))
                .andExpect(jsonPath("$.production").value(3))
                .andExpect(jsonPath("$.rejected").value(2));
    }

    @Test
    void statsCanBeLimitedToOneOwner() throws Exception {
        when(service.counts("aigerim")).thenReturn(new StatusCounts(1, 0, 0, 0));

        mvc.perform(get(BASE + "/stats?owner=aigerim").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        verify(service).counts("aigerim");
    }

    @Test
    void historyReturnsTheStepsOldestFirst() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(service.history(new ModelId(uuid))).thenReturn(List.of(
                new ModelEvent(ModelEvent.REGISTERED, null, ModelStatus.DRAFT, "aigerim", null, null,
                        Instant.parse("2026-12-01T10:00:00Z")),
                new ModelEvent(ModelEvent.PROMOTED, ModelStatus.EVALUATED, ModelStatus.PRODUCTION, "admin", 0.93, null,
                        Instant.parse("2026-12-02T10:00:00Z"))));

        mvc.perform(get(BASE + "/" + uuid + "/events").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("REGISTERED"))
                .andExpect(jsonPath("$[0].fromStatus").doesNotExist())
                .andExpect(jsonPath("$[1].toStatus").value("PRODUCTION"))
                .andExpect(jsonPath("$[1].accuracy").value(0.93))
                .andExpect(jsonPath("$[1].actor").value("admin"));
    }

    @Test
    void historyOfUnknownModelReturns404() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(service.history(new ModelId(uuid))).thenThrow(new ModelNotFound(new ModelId(uuid)));

        mvc.perform(get(BASE + "/" + uuid + "/events").with(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void evaluateWithMeasuredValuesPassesThemToTheService() throws Exception {
        UUID uuid = UUID.randomUUID();
        ModelMetrics metrics = new ModelMetrics(0.88, 0.81, 0.84, 35.0);
        when(evaluation.evaluate(new ModelId(uuid), "user", metrics))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"), ModelStatus.EVALUATED, "Churn",
                        new ModelDetails(null, null, null, null, metrics), "user", null, null, null, null));

        mvc.perform(post(BASE + "/" + uuid + "/evaluate")
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"precision\":0.88,\"recall\":0.81,\"f1\":0.84,\"latencyMs\":35}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EVALUATED"))
                .andExpect(jsonPath("$.precision").value(0.88))
                .andExpect(jsonPath("$.recall").value(0.81))
                .andExpect(jsonPath("$.f1").value(0.84))
                .andExpect(jsonPath("$.latencyMs").value(35.0));
    }

    @Test
    void evaluateWithAMetricOutsideZeroToOneReturns400() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/evaluate")
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"f1\":1.7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("f1")));

        verifyNoInteractions(evaluation);
    }

    @Test
    void adminRejectsWithAReasonAndTheNameFromTheToken() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(rejection.reject(new ModelId(uuid), "admin", "Recall is too low"))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"), ModelStatus.REJECTED, "Churn",
                        ModelDetails.none(), "user", null, "Recall is too low", null, null));

        mvc.perform(post(BASE + "/" + uuid + "/reject")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Recall is too low\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionNote").value("Recall is too low"));
    }

    @Test
    void rejectWithoutAReasonReturns400AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/reject")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("reason must not be blank"));

        verifyNoInteractions(rejection);
    }

    @Test
    void rejectRefusedByPolicyReturns409() throws Exception {
        when(rejection.reject(any(ModelId.class), anyString(), anyString()))
                .thenThrow(new PolicyViolation("Only an EVALUATED model can be rejected, this one is DRAFT!"));

        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/reject")
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"No\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"));
    }

    private static final String UPDATE_BODY =
            "{\"name\":\"Churn v2\",\"description\":\"d\",\"algorithm\":\"Random forest\","
                    + "\"framework\":\"scikit-learn\",\"version\":\"2.0.0\",\"precision\":0.9}";

    private static ModelDetails updatedDetails() {
        return new ModelDetails("d", "Random forest", "scikit-learn", "2.0.0",
                new ModelMetrics(0.9, null, null, null));
    }

    @Test
    void editWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(put(BASE + "/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(drafts);
    }

    @Test
    void editReturns200AndPassesTheTokenNameAndNoAdminFlagForAnOrdinaryUser() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(drafts.update(any(ModelId.class), eq("user"), eq(false), eq("Churn v2"), eq(updatedDetails())))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"),
                        ModelStatus.DRAFT, "Churn v2", updatedDetails(), "user", null, null,
                        Instant.parse("2026-12-05T10:00:00Z"), Instant.parse("2026-12-05T10:05:00Z")));

        mvc.perform(put(BASE + "/" + uuid)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(uuid.toString()))
                .andExpect(jsonPath("$.businessKey").value("ML-17"))
                .andExpect(jsonPath("$.name").value("Churn v2"))
                .andExpect(jsonPath("$.version").value("2.0.0"))
                .andExpect(jsonPath("$.precision").value(0.9));
    }

    @Test
    void editByTheAdminPassesTheAdminFlag() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(drafts.update(any(ModelId.class), eq("admin"), eq(true), anyString(), any(ModelDetails.class)))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"), ModelStatus.DRAFT, "Churn v2"));

        mvc.perform(put(BASE + "/" + uuid)
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isOk());

        verify(drafts).update(any(ModelId.class), eq("admin"), eq(true), eq("Churn v2"), eq(updatedDetails()));
    }

    @Test
    void editWithABlankNameReturns400AndServiceIsNotCalled() throws Exception {
        mvc.perform(put(BASE + "/" + UUID.randomUUID())
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("name")));

        verifyNoInteractions(drafts);
    }

    @Test
    void editWithAMetricOutsideTheRangeReturns400AndServiceIsNotCalled() throws Exception {
        mvc.perform(put(BASE + "/" + UUID.randomUUID())
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Churn\",\"f1\":1.4}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("f1 must be between 0 and 1"));

        verifyNoInteractions(drafts);
    }

    @Test
    void editByAnotherUserReturns403() throws Exception {
        when(drafts.update(any(ModelId.class), anyString(), eq(false), anyString(), any(ModelDetails.class)))
                .thenThrow(new NotOwner());

        mvc.perform(put(BASE + "/" + UUID.randomUUID())
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("only the owner or the admin can change a draft"));
    }

    @Test
    void editOfAModelThatIsNoLongerADraftReturns409() throws Exception {
        when(drafts.update(any(ModelId.class), anyString(), eq(false), anyString(), any(ModelDetails.class)))
                .thenThrow(new PolicyViolation("Only a DRAFT model can be edited, this one is EVALUATED!"));

        mvc.perform(put(BASE + "/" + UUID.randomUUID())
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"))
                .andExpect(jsonPath("$.message").value(containsString("EVALUATED")));
    }

    @Test
    void editOfAMissingModelReturns404() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(drafts.update(any(ModelId.class), anyString(), eq(false), anyString(), any(ModelDetails.class)))
                .thenThrow(new ModelNotFound(new ModelId(uuid)));

        mvc.perform(put(BASE + "/" + uuid)
                        .with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void deleteWithNoTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(delete(BASE + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());

        verifyNoInteractions(drafts);
    }

    @Test
    void deleteReturns204AndPassesTheTokenNameAndNoAdminFlagForAnOrdinaryUser() throws Exception {
        UUID uuid = UUID.randomUUID();

        mvc.perform(delete(BASE + "/" + uuid).with(user()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(drafts).delete(new ModelId(uuid), "user", false);
    }

    @Test
    void deleteByTheAdminPassesTheAdminFlag() throws Exception {
        UUID uuid = UUID.randomUUID();

        mvc.perform(delete(BASE + "/" + uuid).with(admin())).andExpect(status().isNoContent());

        verify(drafts).delete(new ModelId(uuid), "admin", true);
    }

    @Test
    void deleteByAnotherUserReturns403() throws Exception {
        doThrow(new NotOwner()).when(drafts).delete(any(ModelId.class), anyString(), eq(false));

        mvc.perform(delete(BASE + "/" + UUID.randomUUID()).with(user()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void deleteOfAModelThatIsNoLongerADraftReturns409() throws Exception {
        doThrow(new PolicyViolation("Only a DRAFT model can be deleted, this one is PRODUCTION!"))
                .when(drafts).delete(any(ModelId.class), anyString(), eq(false));

        mvc.perform(delete(BASE + "/" + UUID.randomUUID()).with(user()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLICY_VIOLATION"))
                .andExpect(jsonPath("$.message").value(containsString("PRODUCTION")));
    }

    @Test
    void deleteOfAMissingModelReturns404() throws Exception {
        UUID uuid = UUID.randomUUID();
        doThrow(new ModelNotFound(new ModelId(uuid))).when(drafts).delete(any(ModelId.class), anyString(), eq(false));

        mvc.perform(delete(BASE + "/" + uuid).with(user()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void deleteWithAnIdThatIsNotAUuidReturns400() throws Exception {
        mvc.perform(delete(BASE + "/not-a-uuid").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("id must be a UUID"));

        verifyNoInteractions(drafts);
    }
}
