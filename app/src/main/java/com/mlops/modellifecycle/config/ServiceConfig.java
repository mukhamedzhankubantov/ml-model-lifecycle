package com.mlops.modellifecycle.config;

import com.mlops.modellifecycle.domain.AccuracyStopRule;
import com.mlops.modellifecycle.domain.ModelRule;
import com.mlops.modellifecycle.domain.StatusTableRule;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The chain of rules is wired here, not inside domain: domain has no Spring annotation on a rule. */
@Configuration
@EnableConfigurationProperties(PolicyProperties.class)
public class ServiceConfig {

    @Bean
    public ModelRule modelRule(PolicyProperties limits) {
        return ModelRule.allOf(new StatusTableRule(), new AccuracyStopRule(limits.minAccuracy()));
    }
}
