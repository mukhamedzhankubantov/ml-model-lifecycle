package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.DownstreamUnavailable;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.ModelDraftService;
import com.mlops.modellifecycle.service.ModelEvaluationService;
import com.mlops.modellifecycle.service.ModelPromotionService;
import com.mlops.modellifecycle.service.ModelRegistrationService;
import com.mlops.modellifecycle.service.ModelRejectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ModelController.class)
@Import({SecurityConfig.class, CorrelationFilter.class})
@ExtendWith(OutputCaptureExtension.class)
class CorrelationFilterTest {

    private static final String BASE = "/api/v1/models";
    private static final String HEADER = "X-Correlation-Id";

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

    private MvcResult badRequest(String correlationHeader) throws Exception {
        var request = post(BASE).with(admin()).contentType(MediaType.APPLICATION_JSON).content("{}");
        if (correlationHeader != null) {
            request.header(HEADER, correlationHeader);
        }
        return mvc.perform(request).andExpect(status().isBadRequest()).andReturn();
    }

    @Test
    void cleanHeaderIsEchoedAndUsedInTheBody() throws Exception {
        mvc.perform(post(BASE).with(admin()).header(HEADER, "mlops-4421")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HEADER, "mlops-4421"))
                .andExpect(jsonPath("$.correlationId").value("mlops-4421"));
    }

    @Test
    void missingHeaderGetsOneGeneratedIdInHeaderAndBody() throws Exception {
        MvcResult result = badRequest(null);

        String fromHeader = result.getResponse().getHeader(HEADER);
        String fromBody = JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId");
        assertEquals(fromHeader, fromBody);
        assertEquals(fromHeader, UUID.fromString(fromHeader).toString());
    }

    @Test
    void headerLongerThan64IsReplacedAndStillMatches() throws Exception {
        String tooLong = "a".repeat(65);

        MvcResult result = badRequest(tooLong);

        String fromHeader = result.getResponse().getHeader(HEADER);
        String fromBody = JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId");
        assertNotEquals(tooLong, fromHeader);
        assertEquals(fromHeader, fromBody);
    }

    @Test
    void headerWithASpaceIsReplaced() throws Exception {
        MvcResult result = badRequest("bad id");

        String fromHeader = result.getResponse().getHeader(HEADER);
        String fromBody = JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId");
        assertNotEquals("bad id", fromHeader);
        assertEquals(fromHeader, fromBody);
    }

    @Test
    void headerWithJsonCharactersIsReplaced() throws Exception {
        MvcResult result = badRequest("a\"b");

        String fromHeader = result.getResponse().getHeader(HEADER);
        assertNotEquals("a\"b", fromHeader);
        assertEquals(fromHeader, JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId"));
    }

    @Test
    void successfulResponseCarriesTheHeaderToo() throws Exception {
        UUID uuid = UUID.randomUUID();
        when(service.get(new ModelId(uuid)))
                .thenReturn(new ModelItem(new ModelId(uuid), new ModelKey("ML-17"), ModelStatus.DRAFT, "Churn"));
        mvc.perform(get(BASE + "/" + uuid).with(user()).header(HEADER, "mlops-1"))
                .andExpect(header().string(HEADER, "mlops-1"));
    }

    @Test
    void unauthenticatedBodyUsesTheFilterId() throws Exception {
        mvc.perform(get(BASE + "/" + UUID.randomUUID()).header(HEADER, "mlops-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HEADER, "mlops-401"))
                .andExpect(jsonPath("$.correlationId").value("mlops-401"));
    }

    @Test
    void unauthenticatedWithoutHeaderBodyMatchesTheResponseHeader() throws Exception {
        MvcResult result = mvc.perform(get(BASE + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized()).andReturn();

        String fromHeader = result.getResponse().getHeader(HEADER);
        assertEquals(fromHeader, JsonPath.read(result.getResponse().getContentAsString(), "$.correlationId"));
    }

    @Test
    void forbiddenBodyUsesTheFilterId() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/promote").with(user()).header(HEADER, "mlops-403")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accuracy\":0.91}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HEADER, "mlops-403"))
                .andExpect(jsonPath("$.correlationId").value("mlops-403"));
    }

    @Test
    void downstreamFailureLogsOneLineWithTheIdAndNoSecrets(CapturedOutput output) throws Exception {
        when(promotion.promote(any(ModelId.class), any(String.class), anyDouble()))
                .thenThrow(new DownstreamUnavailable("downstream 503"));

        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/promote").with(admin()).header(HEADER, "mlops-4421")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accuracy\":0.91}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.correlationId").value("mlops-4421"));

        String line = output.getAll().lines()
                .filter(l -> l.contains("downstream unavailable"))
                .findFirst().orElse("");
        assertTrue(line.contains("correlationId=mlops-4421"), line);
        assertFalse(output.getAll().contains("Bearer"));
        assertFalse(output.getAll().contains("eyJ"));
    }

    @Test
    void cleanRejectsBlankAndKeepsGoodIds() {
        assertEquals("desk-4421", CorrelationFilter.clean("desk-4421"));
        assertNotEquals("", CorrelationFilter.clean(""));
        assertNotEquals("  ", CorrelationFilter.clean("  "));
        assertEquals(36, CorrelationFilter.clean(null).length());
    }
}
