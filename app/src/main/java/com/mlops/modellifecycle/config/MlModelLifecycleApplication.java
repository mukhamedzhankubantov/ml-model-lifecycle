package com.mlops.modellifecycle.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** The one entry point. It lives in config, so it scans the parent package: handler, service, client, security. */
@SpringBootApplication(scanBasePackages = "com.mlops.modellifecycle")
public class MlModelLifecycleApplication {

    public static void main(String[] args) {
        SpringApplication.run(MlModelLifecycleApplication.class, args);
    }
}
