package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.ActivityEntry;
import com.mlops.modellifecycle.domain.CatalogItem;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.ActivityService;
import com.mlops.modellifecycle.service.CatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({CatalogController.class, ActivityController.class})
@Import(SecurityConfig.class)
class CatalogAndActivityControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CatalogService catalog;

    @MockitoBean
    ActivityService activity;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static RequestPostProcessor user() {
        return jwt().jwt(j -> j.subject("user"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.USER));
    }

    @Test
    void catalogNeedsAToken() throws Exception {
        mvc.perform(get("/api/v1/catalog")).andExpect(status().isUnauthorized());

        verifyNoInteractions(catalog);
    }

    @Test
    void catalogListsTheModelsWithTheirFacts() throws Exception {
        when(catalog.list()).thenReturn(List.of(new CatalogItem(
                "google-bert/bert-base-uncased", "google-bert", "bert-base-uncased", "fill-mask", "transformers",
                "apache-2.0", 31_603_088L, 2839, 110_106_428L, false, List.of("bert", "en"),
                Instant.parse("2022-03-02T23:29:04Z"), Instant.parse("2024-02-19T11:06:12Z"))));

        mvc.perform(get("/api/v1/catalog").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("google-bert/bert-base-uncased"))
                .andExpect(jsonPath("$[0].task").value("fill-mask"))
                .andExpect(jsonPath("$[0].license").value("apache-2.0"))
                .andExpect(jsonPath("$[0].downloads").value(31_603_088))
                .andExpect(jsonPath("$[0].parameters").value(110_106_428))
                .andExpect(jsonPath("$[0].tags[1]").value("en"));
    }

    @Test
    void activityNeedsAToken() throws Exception {
        mvc.perform(get("/api/v1/activity")).andExpect(status().isUnauthorized());

        verifyNoInteractions(activity);
    }

    @Test
    void activityDefaultsToTheLatestHundredAndShowsTheModel() throws Exception {
        UUID id = UUID.randomUUID();
        when(activity.recent(100)).thenReturn(List.of(new ActivityEntry(
                ModelEvent.REJECTED, ModelStatus.EVALUATED, ModelStatus.REJECTED, "admin", null,
                "Recall is too low", Instant.parse("2026-12-05T10:00:00Z"), id, "Fraud", "ML-102", "1.4.0")));

        mvc.perform(get("/api/v1/activity").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("REJECTED"))
                .andExpect(jsonPath("$[0].toStatus").value("REJECTED"))
                .andExpect(jsonPath("$[0].note").value("Recall is too low"))
                .andExpect(jsonPath("$[0].modelId").value(id.toString()))
                .andExpect(jsonPath("$[0].modelName").value("Fraud"))
                .andExpect(jsonPath("$[0].version").value("1.4.0"));
    }

    @Test
    void activityPassesTheGivenLimit() throws Exception {
        when(activity.recent(25)).thenReturn(List.of());

        mvc.perform(get("/api/v1/activity?limit=25").with(user())).andExpect(status().isOk());

        verify(activity).recent(25);
    }

    @Test
    void aLimitThatIsNotANumberReturns400WithoutTheWrongUuidMessage() throws Exception {
        mvc.perform(get("/api/v1/activity?limit=abc").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("limit is not valid"));

        verify(activity, org.mockito.Mockito.never()).recent(anyInt());
    }
}
