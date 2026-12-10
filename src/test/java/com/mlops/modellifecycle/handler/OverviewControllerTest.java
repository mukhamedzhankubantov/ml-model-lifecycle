package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.Overview;
import com.mlops.modellifecycle.domain.StatusCounts;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.OverviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OverviewController.class)
@Import(SecurityConfig.class)
class OverviewControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OverviewService overview;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static RequestPostProcessor user() {
        return jwt().jwt(j -> j.subject("user"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.USER));
    }

    @Test
    void needsAToken() throws Exception {
        mvc.perform(get("/api/v1/overview")).andExpect(status().isUnauthorized());

        verifyNoInteractions(overview);
    }

    @Test
    void returnsTheNumbersAndAsksForUtcWhenNoOffsetIsGiven() throws Exception {
        UUID id = UUID.randomUUID();
        when(overview.overview(0)).thenReturn(new Overview(
                new StatusCounts(5, 4, 3, 2), 0.875,
                List.of(new Overview.Count("PyTorch", 7)),
                List.of(new Overview.Count("Not set", 2)),
                List.of(new Overview.Ranked(id, "Churn", "1.2.0", 0.91)),
                List.of(new Overview.Ranked(id, "Churn", "1.2.0", 0.93)),
                List.of(new Overview.Day(LocalDate.parse("2026-12-05"), 6))));

        mvc.perform(get("/api/v1/overview").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(14))
                .andExpect(jsonPath("$.counts.production").value(3))
                .andExpect(jsonPath("$.averageProductionAccuracy").value(0.875))
                .andExpect(jsonPath("$.frameworks[0].label").value("PyTorch"))
                .andExpect(jsonPath("$.frameworks[0].count").value(7))
                .andExpect(jsonPath("$.algorithms[0].label").value("Not set"))
                .andExpect(jsonPath("$.bestByF1[0].name").value("Churn"))
                .andExpect(jsonPath("$.bestByF1[0].id").value(id.toString()))
                .andExpect(jsonPath("$.bestByF1[0].value").value(0.91))
                .andExpect(jsonPath("$.productionByAccuracy[0].version").value("1.2.0"))
                .andExpect(jsonPath("$.stepsPerDay[0].day").value("2026-12-05"))
                .andExpect(jsonPath("$.stepsPerDay[0].steps").value(6));
    }

    @Test
    void passesTheViewersOffset() throws Exception {
        when(overview.overview(300)).thenReturn(new Overview(
                new StatusCounts(0, 0, 0, 0), null, List.of(), List.of(), List.of(), List.of(), List.of()));

        mvc.perform(get("/api/v1/overview?offsetMinutes=300").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(0))
                .andExpect(jsonPath("$.frameworks.length()").value(0));

        verify(overview).overview(300);
    }

    @Test
    void anOffsetThatIsNotANumberIs400() throws Exception {
        mvc.perform(get("/api/v1/overview?offsetMinutes=soon").with(user()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("offsetMinutes is not valid"));

        verifyNoInteractions(overview);
    }
}
