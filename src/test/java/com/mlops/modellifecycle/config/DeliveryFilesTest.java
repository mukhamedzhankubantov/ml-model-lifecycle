package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class DeliveryFilesTest {

    @Autowired
    Environment env;

    @Test
    void portFallsBackTo8080WhenPortIsNotSet() {
        assertEquals("8080", env.getProperty("server.port"));
    }

    @Test
    void dockerfileIsAJreAndOneJarRunAsNonRootWithoutSecrets() throws IOException {
        String dockerfile = Files.readString(Path.of("Dockerfile"));

        assertTrue(dockerfile.contains("FROM maven:3.9-eclipse-temurin-21 AS build"));
        assertTrue(dockerfile.contains("FROM eclipse-temurin:21-jre-jammy"));
        assertTrue(dockerfile.contains("USER app"));
        assertTrue(dockerfile.contains("COPY --from=build /src/target/*.jar app.jar"));
        assertFalse(dockerfile.contains("COPY . ."));
        assertFalse(dockerfile.contains("ENV "));
        assertFalse(dockerfile.contains("ARG "));
        assertFalse(dockerfile.contains("CSS_DB_PASSWORD"));
        assertFalse(dockerfile.contains("CSS_JWT_SECRET"));
    }

    @Test
    void ciBuildsTheImageAndPublishesItOnlyFromMainAfterVerify() throws IOException {
        String ci = Files.readString(Path.of(".github/workflows/ci.yml"));
        int publish = ci.indexOf("  publish:");

        assertTrue(ci.contains("on: [push, pull_request]"));
        assertTrue(ci.contains("docker build"), "verify builds the image");
        assertTrue(publish > 0, "there is a publish job");
        String job = ci.substring(publish);
        assertTrue(job.contains("needs: verify"), "no publish without a green verify");
        assertTrue(job.contains("github.ref == 'refs/heads/main'"), "only main is published");
        assertTrue(job.contains("secrets.GITHUB_TOKEN"), "the workflow token, not a stored secret");
        assertTrue(ci.indexOf("packages: write") > publish, "write access to packages only on the publish job");
        assertFalse(ci.contains("ghp_") || ci.contains("gho_"), "no token in the file");
    }

    @Test
    void dockerignoreKeepsBuildOutputAndEnvFilesOut() throws IOException {
        String ignore = Files.readString(Path.of(".dockerignore"));

        assertTrue(ignore.lines().anyMatch("target"::equals));
        assertTrue(ignore.lines().anyMatch(".env"::equals));
    }
}
