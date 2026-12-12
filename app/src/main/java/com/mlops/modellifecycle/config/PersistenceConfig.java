package com.mlops.modellifecycle.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Where the entity and the repository live. Kept apart from the application class so a web slice test skips it. */
@Configuration
@EntityScan("com.mlops.modellifecycle.persistence")
@EnableJpaRepositories("com.mlops.modellifecycle.persistence")
public class PersistenceConfig {
}
