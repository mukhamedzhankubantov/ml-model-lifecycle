package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.CatalogItem;
import com.mlops.modellifecycle.persistence.CatalogJdbc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CatalogService {
    private final CatalogJdbc catalog;

    public CatalogService(CatalogJdbc catalog) {
        this.catalog = catalog;
    }

    @Transactional(readOnly = true)
    public List<CatalogItem> list() {
        return catalog.findAll();
    }
}
