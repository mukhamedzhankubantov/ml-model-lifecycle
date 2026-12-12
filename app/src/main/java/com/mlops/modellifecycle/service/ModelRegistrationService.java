package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.DuplicateModel;
import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelNotFound;
import com.mlops.modellifecycle.persistence.ModelEntity;
import com.mlops.modellifecycle.persistence.ModelJpaRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;

@Service
public class ModelRegistrationService {

    private static final String UNIQUE_VIOLATION = "23505";

    private final ModelJpaRepository models;

    public ModelRegistrationService(ModelJpaRepository models) {
        this.models = models;
    }

    /** Registers a DRAFT. A second register of the same business key throws and leaves the first row alone. */
    @Transactional
    public ModelItem register(ModelKey key, String name) {
        ModelEntity entity = ModelEntity.draft(ModelId.newId(), key, name);
        try {
            models.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            if (isUniqueViolation(ex)) {
                throw new DuplicateModel(key.value());
            }
            throw ex;
        }
        return entity.toDomain();
    }

    @Transactional(readOnly = true)
    public ModelItem get(ModelId id) {
        return models.findById(id.value()).map(ModelEntity::toDomain).orElseThrow(() -> new ModelNotFound(id));
    }

    private static boolean isUniqueViolation(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
