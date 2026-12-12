package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.ModelId;
import com.mlops.modellifecycle.domain.ModelItem;
import com.mlops.modellifecycle.domain.ModelKey;
import com.mlops.modellifecycle.domain.ModelStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Maps the ml_model table written in Flyway V1. Hibernate only validates it, it never creates it. */
@Entity
@Table(name = "ml_model")
public class ModelEntity {

    @Id
    private UUID id;

    @Column(name = "business_key", nullable = false, updatable = false)
    private String businessKey;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String status;

    private Double accuracy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ModelEntity() {
    }

    public static ModelEntity draft(ModelId id, ModelKey key, String name) {
        ModelEntity entity = new ModelEntity();
        entity.id = id.value();
        entity.businessKey = key.value();
        entity.name = name;
        entity.status = ModelStatus.DRAFT.name();
        entity.createdAt = Instant.now();
        entity.updatedAt = entity.createdAt;
        return entity;
    }

    public void moveTo(ModelStatus newStatus) {
        this.status = newStatus.name();
        this.updatedAt = Instant.now();
    }

    public void measured(double accuracy) {
        this.accuracy = accuracy;
    }

    public ModelStatus status() {
        return ModelStatus.of(status);
    }

    public double accuracyOrZero() {
        return accuracy == null ? 0.0 : accuracy;
    }

    public ModelItem toDomain() {
        return new ModelItem(new ModelId(id), new ModelKey(businessKey), name, ModelStatus.of(status),
                accuracy, createdAt);
    }
}
