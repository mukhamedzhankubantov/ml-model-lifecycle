package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelMetrics;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.persistence.ModelEventJdbc;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import com.mlops.modellifecycle.security.Roles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelEvaluationService {
    private static final Logger log = LoggerFactory.getLogger(ModelEvaluationService.class);

    private final ModelJdbc models;
    private final ModelEventJdbc events;
    private final ModelService policyAndRegistry;

    public ModelEvaluationService(ModelJdbc models, ModelEventJdbc events, ModelService policyAndRegistry) {
        this.models = models;
        this.events = events;
        this.policyAndRegistry = policyAndRegistry;
    }

    @PreAuthorize("hasAnyRole('" + Roles.USER + "','" + Roles.ADMIN + "')")
    @Transactional
    public ModelItem evaluate(ModelId id, String actor) {
        return evaluate(id, actor, ModelMetrics.none());
    }

    @PreAuthorize("hasAnyRole('" + Roles.USER + "','" + Roles.ADMIN + "')")
    @Transactional
    public ModelItem evaluate(ModelId id, String actor, ModelMetrics metrics) {
        ModelItem item = models.findById(id).orElseThrow(() -> new ModelNotFound(id));

        policyAndRegistry.changeModelStatus(id, item.status(), ModelStatus.EVALUATED, 0.0);

        if (!models.updateStatus(id, item.status(), ModelStatus.EVALUATED)) {
            throw new PolicyViolation("model status changed while evaluating, try again");
        }
        models.updateMetrics(id, metrics);
        events.add(id, ModelEvent.EVALUATED, item.status(), ModelStatus.EVALUATED, actor, null, null);
        log.info("model {} evaluated {} -> EVALUATED by {}", id.getValue(), item.status(), actor);
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }
}
