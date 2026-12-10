package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.domain.QualityGate;
import com.mlops.modellifecycle.persistence.ModelEventJdbc;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import com.mlops.modellifecycle.security.Roles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelPromotionService {
    private static final Logger log = LoggerFactory.getLogger(ModelPromotionService.class);

    private final ModelJdbc models;
    private final ModelEventJdbc events;
    private final ModelService policyAndRegistry;
    private final QualityGate gate;

    public ModelPromotionService(ModelJdbc models, ModelEventJdbc events, ModelService policyAndRegistry,
                                 QualityGate gate) {
        this.models = models;
        this.events = events;
        this.policyAndRegistry = policyAndRegistry;
        this.gate = gate;
    }

    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    @Transactional
    public ModelItem promote(ModelId id, String actor, double accuracy) {
        ModelItem item = models.findById(id).orElseThrow(() -> new ModelNotFound(id));

        if (item.status() == ModelStatus.PRODUCTION) {
            return item;
        }

        gate.check(item.details().metrics()); // before the registry is called, a failed gate must publish nothing
        policyAndRegistry.changeModelStatus(id, item.status(), ModelStatus.PRODUCTION, accuracy);

        if (!models.updateStatus(id, item.status(), ModelStatus.PRODUCTION, accuracy)) {
            throw new PolicyViolation("model status changed while promoting, try again");
        }
        events.add(id, ModelEvent.PROMOTED, item.status(), ModelStatus.PRODUCTION, actor, accuracy, null);
        log.info("model {} promoted {} -> PRODUCTION by {}", id.getValue(), item.status(), actor);
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }
}
