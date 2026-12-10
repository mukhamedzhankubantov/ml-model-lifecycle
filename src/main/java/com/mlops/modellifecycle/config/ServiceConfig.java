package com.mlops.modellifecycle.config;

import com.mlops.modellifecycle.domain.AccuracyStopRule;
import com.mlops.modellifecycle.domain.EvaluationRule;
import com.mlops.modellifecycle.domain.ModelPolicy;
import com.mlops.modellifecycle.domain.QualityGate;
import com.mlops.modellifecycle.domain.RejectionRule;
import com.mlops.modellifecycle.domain.TransitionRule;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.List;

@Configuration
@EnableConfigurationProperties(PolicyProperties.class)
public class ServiceConfig {
    @Bean
    public ModelPolicy modelPolicy(PolicyProperties limits) {
        return new ModelPolicy(List.of(
                new TransitionRule(),
                new EvaluationRule(),
                new RejectionRule(),
                new AccuracyStopRule(limits.minAccuracy())
        ));
    }

    @Bean
    public QualityGate qualityGate(PolicyProperties limits) {
        return new QualityGate(limits.minF1(), limits.maxLatencyMs());
    }
}
