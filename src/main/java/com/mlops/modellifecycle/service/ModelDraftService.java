package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.NotOwner;
import com.mlops.modellifecycle.domain.PolicyViolation;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import com.mlops.modellifecycle.security.Roles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fixing or removing a model that nobody has judged yet. Only a DRAFT can be changed: once a model is
 * evaluated, promoted or rejected, what was decided about it stays as it is. The owner and the admin may
 * do it. The business key never changes.
 */
@Service
public class ModelDraftService {
    private static final Logger log = LoggerFactory.getLogger(ModelDraftService.class);

    private final ModelJdbc models;

    public ModelDraftService(ModelJdbc models) {
        this.models = models;
    }

    @PreAuthorize("hasAnyRole('" + Roles.USER + "', '" + Roles.ADMIN + "')")
    @Transactional
    public ModelItem update(ModelId id, String actor, boolean admin, String name, ModelDetails details) {
        changeable(id, actor, admin, "edited");

        if (!models.updateDraft(id, name, details)) {
            throw new PolicyViolation("model status changed while editing, try again");
        }
        log.info("draft {} edited by {}", id.getValue(), actor);
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }

    @PreAuthorize("hasAnyRole('" + Roles.USER + "', '" + Roles.ADMIN + "')")
    @Transactional
    public void delete(ModelId id, String actor, boolean admin) {
        changeable(id, actor, admin, "deleted");

        if (!models.deleteDraft(id)) {
            throw new PolicyViolation("model status changed while deleting, try again");
        }
        log.info("draft {} deleted by {}", id.getValue(), actor);
    }

    private void changeable(ModelId id, String actor, boolean admin, String verb) {
        ModelItem item = models.findById(id).orElseThrow(() -> new ModelNotFound(id));

        if (!admin && !(item.owner() != null && item.owner().equalsIgnoreCase(actor))) {
            throw new NotOwner();
        }
        if (item.status() != ModelStatus.DRAFT) {
            throw new PolicyViolation("Only a DRAFT model can be " + verb + ", this one is " + item.status() + "!");
        }
    }
}
