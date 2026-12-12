package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** springdoc lists the statuses the README promises. The spec is open, no token needed. */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
@AutoConfigureMockMvc
class OpenApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void createListsCreated201BadRequest400AndDuplicate409() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/models'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/models'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/models'].post.responses['409']").exists());
    }

    @Test
    void getListsOk200AndNotFound404() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/models/{id}'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/models/{id}'].get.responses['404']").exists());
    }

    @Test
    void promoteListsForbiddenDownstreamUnavailableAndRejected() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/models/{id}/promote'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/models/{id}/promote'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/models/{id}/promote'].post.responses['503']").exists());
    }

    @Test
    void swaggerUiIsServed() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }
}
