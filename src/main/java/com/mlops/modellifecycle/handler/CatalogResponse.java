package com.mlops.modellifecycle.handler;

import com.mlops.modellifecycle.domain.CatalogItem;

import java.time.Instant;
import java.util.List;

public record CatalogResponse(String id, String author, String name, String task, String library,
                              String license, long downloads, int likes, Long parameters, boolean gated,
                              List<String> tags, Instant createdAt, Instant lastModified) {

    public static CatalogResponse from(CatalogItem item) {
        return new CatalogResponse(item.hfId(), item.author(), item.name(), item.task(), item.library(),
                item.license(), item.downloads(), item.likes(), item.parameters(), item.gated(),
                item.tags(), item.createdAt(), item.lastModified());
    }
}
