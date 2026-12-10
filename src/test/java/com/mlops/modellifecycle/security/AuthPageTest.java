package com.mlops.modellifecycle.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class AuthPageTest {

    @Autowired
    MockMvc mvc;

    @Test
    void rootServesTheOwnPageNotASpringLogin() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));
    }

    @Test
    void indexHasTheLoginAndRegistrationFormsAndNoDevShortcuts() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ML Model Lifecycle")))
                .andExpect(content().string(containsString("login-form")))
                .andExpect(content().string(containsString("register-form")))
                .andExpect(content().string(containsString("type=\"password\"")))
                .andExpect(content().string(not(containsString("admin-dev"))))
                .andExpect(content().string(not(containsString("dev only"))))
                .andExpect(content().string(not(containsString("scientist-dev"))))
                .andExpect(content().string(not(containsString("Please sign in"))));
    }

    @Test
    void indexHasTheModelDashboardAndTheRegisterForm() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"search\"")))
                .andExpect(content().string(containsString("id=\"models-body\"")))
                .andExpect(content().string(containsString("id=\"create-dialog\"")))
                .andExpect(content().string(containsString("id=\"detail-dialog\"")))
                .andExpect(content().string(containsString("name=\"algorithm\"")))
                .andExpect(content().string(containsString("name=\"framework\"")))
                .andExpect(content().string(containsString("name=\"description\"")))
                .andExpect(content().string(containsString("id=\"page-review\"")))
                .andExpect(content().string(containsString("data-filter=\"REJECTED\"")))
                .andExpect(content().string(containsString("id=\"page-catalog\"")))
                .andExpect(content().string(containsString("id=\"page-overview\"")))
                .andExpect(content().string(containsString("id=\"page-activity\"")))
                .andExpect(content().string(containsString("id=\"compare-dialog\"")))
                .andExpect(content().string(containsString("Hugging Face Hub")));
    }

    @Test
    void cssAndScriptAreOpen() throws Exception {
        mvc.perform(get("/styles.css")).andExpect(status().isOk());
        mvc.perform(get("/app.js")).andExpect(status().isOk());
    }

    @Test
    void everyImageTheHomePageUsesIsServedWithNoToken() throws Exception {
        String html = mvc.perform(get("/index.html")).andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("src=\"(img/[^\"]+)\"").matcher(html);

        int count = 0;
        while (m.find()) {
            count++;
            mvc.perform(get("/" + m.group(1)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
        }
        org.junit.jupiter.api.Assertions.assertTrue(count >= 3, "expected the page to use its images, found " + count);
    }

    @Test
    void scriptKeepsTheTokenOutOfBrowserStorageAndHtml() throws Exception {
        String js = mvc.perform(get("/app.js")).andReturn().getResponse().getContentAsString();

        org.junit.jupiter.api.Assertions.assertAll(
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("localStorage"), "localStorage"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("sessionStorage"), "sessionStorage"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("document.cookie"), "cookies"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("innerHTML"), "innerHTML"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("location.hash"), "token in URL"),
                () -> org.junit.jupiter.api.Assertions.assertTrue(js.contains("/api/v1/auth/login")),
                () -> org.junit.jupiter.api.Assertions.assertTrue(js.contains("/api/v1/auth/register")),
                () -> org.junit.jupiter.api.Assertions.assertTrue(js.contains("X-Correlation-Id")),
                () -> org.junit.jupiter.api.Assertions.assertTrue(js.contains("Bearer ")),
                () -> org.junit.jupiter.api.Assertions.assertFalse(js.contains("admin-dev"), "demo password in the script"));
    }

    @Test
    void openingThePageDoesNotOpenTheApi() throws Exception {
        mvc.perform(get("/api/v1/models/00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isUnauthorized());
    }
}
