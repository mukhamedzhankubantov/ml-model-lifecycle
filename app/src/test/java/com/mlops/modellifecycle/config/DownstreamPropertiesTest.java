package com.mlops.modellifecycle.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The dev profile reads the downstream settings from yaml. No socket is opened. */
@SpringBootTest(classes = MlModelLifecycleApplication.class)
class DownstreamPropertiesTest {

    @Autowired
    DownstreamProperties downstream;

    @Test
    void devYamlGivesTheLocalBaseUrlAndTwoSeconds() {
        assertEquals("http://localhost:9090", downstream.baseUrl());
        assertEquals(Duration.ofSeconds(2), downstream.timeout());
    }
}
