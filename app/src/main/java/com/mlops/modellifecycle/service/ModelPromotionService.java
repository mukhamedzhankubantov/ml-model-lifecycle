package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelPolicy;
import com.mlops.modellifecycle.domain.ModelRegistryPort;
import com.mlops.modellifecycle.domain.ModelRule;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.persistence.ModelEntity;
import com.mlops.modellifecycle.persistence.ModelJpaRepository;
import com.mlops.modellifecycle.security.Roles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelPromotionService {
    private static final Logger log = LoggerFactory.getLogger(ModelPromotionService.class);

    private final ModelJpaRepository models;
    private final ModelRegistryPort registry;
    private final ModelPolicy policy;

    public ModelPromotionService(ModelJpaRepository models, ModelRegistryPort registry, ModelRule rule) {
        this.models = models;
        this.registry = registry;
        this.policy = new ModelPolicy(rule);
    }

    /**
     * The locked action: EVALUATED to PRODUCTION, lead only. The registry call is required and comes first:
     * if it fails, the exception leaves the transaction and the row stays EVALUATED.
     */
    @PreAuthorize("hasRole('" + Roles.LEAD + "')")
    @Transactional
    public ModelItem promote(ModelId id, String actor) {
        ModelEntity entity = models.findById(id.value()).orElseThrow(() -> new ModelNotFound(id));

        if (entity.status() instanceof ModelStatus.Production) {
            return entity.toDomain();
        }

        ModelStatus next = policy.move(entity.status(), ModelStatus.PRODUCTION, entity.accuracyOrZero());
        registry.publish(id);
        entity.moveTo(next);

        log.info("model {} promoted to PRODUCTION by {}", id.value(), actor);
        return entity.toDomain();
    }
}
