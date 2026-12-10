package com.mlops.modellifecycle.domain;

/**
 * What a person says about a model when registering it. Everything is optional;
 * blank text becomes "nothing said" and the version falls back to 1.0.0.
 */
public record ModelDetails(String description, String algorithm, String framework, String version,
                           ModelMetrics metrics) {
    public static final String DEFAULT_VERSION = "1.0.0";

    public ModelDetails {
        description = description == null ? "" : description.strip();
        algorithm = blankToNull(algorithm);
        framework = blankToNull(framework);
        version = version == null || version.isBlank() ? DEFAULT_VERSION : version.strip();
        metrics = metrics == null ? ModelMetrics.none() : metrics;
    }

    public ModelDetails(String description, String algorithm, String framework, String version) {
        this(description, algorithm, framework, version, null);
    }

    public static ModelDetails none() {
        return new ModelDetails(null, null, null, null, null);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
