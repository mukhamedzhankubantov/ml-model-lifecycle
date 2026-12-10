package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.DuplicateModel;
import com.mlops.modellifecycle.domain.ModelDetails;
import com.mlops.modellifecycle.domain.ModelEvent;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.domain.ModelPage;
import com.mlops.modellifecycle.domain.ModelQuery;
import com.mlops.modellifecycle.domain.ModelStatus;
import com.mlops.modellifecycle.domain.StatusCounts;
import com.mlops.modellifecycle.persistence.ModelEventJdbc;
import com.mlops.modellifecycle.persistence.ModelJdbc;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ModelRegistrationService {
    public static final int MAX_PAGE_SIZE = 500;

    private final ModelJdbc models;
    private final ModelEventJdbc events;

    public ModelRegistrationService(ModelJdbc models, ModelEventJdbc events) {
        this.models = models;
        this.events = events;
    }

    @Transactional
    public ModelItem register(ModelId id, ModelKey key, String name, ModelDetails details, String actor) {
        try {
            models.insert(id, key, ModelStatus.DRAFT, name, details, actor);
        } catch (DuplicateKeyException ex) {
            throw new DuplicateModel(key.getValue()); // unchecked -> rollback
        }
        events.add(id, ModelEvent.REGISTERED, null, ModelStatus.DRAFT, actor, null, null);
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }

    @Transactional(readOnly = true)
    public ModelItem get(ModelId id) {
        return models.findById(id).orElseThrow(() -> new ModelNotFound(id));
    }

    /** The page and the size are kept sensible here: one request can never pull more than 500 models. */
    @Transactional(readOnly = true)
    public ModelPage page(ModelQuery query, int page, int size) {
        return models.findPage(query, Math.max(0, page), Math.max(1, Math.min(size, MAX_PAGE_SIZE)));
    }

    /** Models per status, over everyone's models or only the given owner's. */
    @Transactional(readOnly = true)
    public StatusCounts counts(String owner) {
        String who = owner == null || owner.isBlank() ? null : owner.strip();
        return models.counts(who);
    }

    @Transactional(readOnly = true)
    public List<ModelEvent> history(ModelId id) {
        models.findById(id).orElseThrow(() -> new ModelNotFound(id));
        return events.findByModel(id);
    }

    @Transactional
    public void insertTwice(ModelKey key) {
        models.insert(ModelId.newId(), key, ModelStatus.DRAFT, "Churn model");
        try {
            models.insert(ModelId.newId(), key, ModelStatus.DRAFT, "Churn model again");
        } catch (DuplicateKeyException ex) {
            throw new DuplicateModel(key.getValue()); // unchecked -> rollback
        }
    }
}
