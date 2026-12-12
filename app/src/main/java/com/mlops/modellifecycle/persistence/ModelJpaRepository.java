package com.mlops.modellifecycle.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ModelJpaRepository extends JpaRepository<ModelEntity, UUID> {

    long countByBusinessKey(String businessKey);
}
