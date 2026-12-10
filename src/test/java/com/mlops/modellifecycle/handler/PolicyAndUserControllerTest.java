package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.config.ServiceConfig;
import com.mlops.modellifecycle.domain.UserSummary;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.UserDirectoryService;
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

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({PolicyController.class, UserController.class})
@Import({SecurityConfig.class, ServiceConfig.class})
class PolicyAndUserControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserDirectoryService directory;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject(role.toLowerCase()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void policyNeedsAToken() throws Exception {
        mvc.perform(get("/api/v1/policy")).andExpect(status().isUnauthorized());
    }

    @Test
    void policyShowsTheThresholdsToAnyone() throws Exception {
        mvc.perform(get("/api/v1/policy").with(as(Roles.USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minAccuracy").value(0.8))
                .andExpect(jsonPath("$.minF1").value(0.7))
                .andExpect(jsonPath("$.maxLatencyMs").value(500.0));
    }

    @Test
    void usersNeedAToken() throws Exception {
        mvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());

        verifyNoInteractions(directory);
    }

    @Test
    void anOrdinaryUserCannotListAccounts() throws Exception {
        mvc.perform(get("/api/v1/users").with(as(Roles.USER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(directory);
    }

    @Test
    void theAdminSeesEveryAccountAndNoPasswordHash() throws Exception {
        when(directory.list()).thenReturn(List.of(
                new UserSummary("admin", "ADMIN", Instant.parse("2026-12-01T08:00:00Z"), 0, 4,
                        Instant.parse("2026-12-05T10:00:00Z")),
                new UserSummary("demo.user", "USER", Instant.parse("2026-12-02T08:00:00Z"), 3, 5, null)));

        mvc.perform(get("/api/v1/users").with(as(Roles.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].username").value("admin"))
                .andExpect(jsonPath("$[0].role").value("ADMIN"))
                .andExpect(jsonPath("$[0].steps").value(4))
                .andExpect(jsonPath("$[1].models").value(3))
                .andExpect(jsonPath("$[1].lastActiveAt").doesNotExist())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$[0].password").doesNotExist());

        verify(directory).list();
    }
}
