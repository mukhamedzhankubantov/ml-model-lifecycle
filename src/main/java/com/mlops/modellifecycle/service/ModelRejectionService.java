package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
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
public class ModelRejectionService {
    private static final Logger log = LoggerFactory.getLogger(ModelRejectionService.class);

    private final ModelJdbc models;
    private final ModelEventJdbc events;
    private final ModelService policyAndRegistry;

    public ModelRejectionService(ModelJdbc models, ModelEventJdbc events, ModelService policyAndRegistry) {
        this.models = models;
        this.events = events;
        this.policyAndRegistry = policyAndRegistry;
    }

    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    @Transactional
    public ModelItem reject(ModelId id, String actor, String reason) {
        ModelItem item = models.findById(id).orElseThrow(() -> new ModelNotFound(id));

        policyAndRegistry.changeModelStatus(id, item.status(), ModelStatus.REJECTED, 0.0);

        if (!models.reject(id, item.status(), reason)) {
            throw new PolicyViolation("model status changed while rejecting, try again");
        }
        events.add(id, ModelEvent.REJECTED, item.status(), ModelStatus.REJECTED, actor, null, reason);
        log.info("model {} rejected {} -> REJECTED by {}", id.getValue(), item.status(), actor);
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }
}
