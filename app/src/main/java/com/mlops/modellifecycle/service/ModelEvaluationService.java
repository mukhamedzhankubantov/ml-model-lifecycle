package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelPolicy;
import com.mlops.modellifecycle.domain.ModelRule;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.persistence.ModelEntity;
import com.mlops.modellifecycle.persistence.ModelJpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelEvaluationService {

    private final ModelJpaRepository models;
    private final ModelPolicy policy;

    public ModelEvaluationService(ModelJpaRepository models, ModelRule rule) {
        this.models = models;
        this.policy = new ModelPolicy(rule);
    }

    /** DRAFT to EVALUATED, with the measured accuracy. Both roles may do it. */
    @Transactional
    public ModelItem evaluate(ModelId id, double accuracy) {
        ModelEntity entity = models.findById(id.value()).orElseThrow(() -> new ModelNotFound(id));
        ModelStatus next = policy.move(entity.status(), ModelStatus.EVALUATED, accuracy);
        entity.measured(accuracy);
        entity.moveTo(next);
        return entity.toDomain();
    }
}
