package com.mlops.modellifecycle.domain;

import java.time.Instant;
import java.util.List;

/** A public model from the Hugging Face Hub: reference information, not one of our own models. */
public record CatalogItem(String hfId, String author, String name, String task, String library,
                          String license, long downloads, int likes, Long parameters, boolean gated,
                          List<String> tags, Instant createdAt, Instant lastModified) {
}
