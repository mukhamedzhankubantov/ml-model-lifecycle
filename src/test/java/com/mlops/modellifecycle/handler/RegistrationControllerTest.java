package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.UsernameTaken;
import com.mlops.modellifecycle.security.Roles;
import com.mlops.modellifecycle.security.SecurityConfig;
import com.mlops.modellifecycle.service.UserRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RegistrationController.class)
@Import(SecurityConfig.class)
class RegistrationControllerTest {

    private static final String REGISTER = "/api/v1/auth/register";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserRegistrationService registration;

    @MockitoBean
    JwtDecoder jwtDecoder;

    private String body(String username, String password) {
        return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password);
    }

    @Test
    void registersWithoutAnyTokenAndAnswersUser() throws Exception {
        when(registration.register("aigerim", "long-password")).thenReturn(Roles.USER);

        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("aigerim", "long-password")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("aigerim"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void roleInTheBodyIsIgnored() throws Exception {
        when(registration.register(anyString(), anyString())).thenReturn(Roles.USER);

        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"mallory\",\"password\":\"long-password\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));

        verify(registration).register("mallory", "long-password");
    }

    @Test
    void shortUsernameIs400() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("ab", "long-password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));

        verifyNoInteractions(registration);
    }

    @Test
    void usernameWithSpacesOrSymbolsIs400() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("bad name!", "long-password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));

        verifyNoInteractions(registration);
    }

    @Test
    void shortPasswordIs400() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("aigerim", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("password must be 8-72 printable ASCII characters"));

        verifyNoInteractions(registration);
    }

    @Test
    void tooLongPasswordIs400() throws Exception {
        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("aigerim", "x".repeat(73))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(registration);
    }

    @Test
    void takenUsernameIs409() throws Exception {
        when(registration.register(any(), any())).thenThrow(new UsernameTaken("admin"));

        mvc.perform(post(REGISTER).contentType(MediaType.APPLICATION_JSON).content(body("admin", "long-password")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
                .andExpect(jsonPath("$.correlationId").exists());
    }
}
