package com.mlops.modellifecycle.domain;

/**
 * What a model list is asked for. Every part is optional: no status means all statuses, no text means no
 * search, no owner means everyone's models. The text is looked for in the name, key, owner, algorithm,
 * framework and description, without regard to letter case.
 */
public record ModelQuery(ModelStatus status, String text, String owner, ModelSort sort) {
    public static final int MAX_TEXT = 100;

    public ModelQuery {
        text = clean(text);
        owner = clean(owner);
        sort = sort == null ? ModelSort.NEWEST : sort;
    }

    public static ModelQuery everything() {
        return new ModelQuery(null, null, null, ModelSort.NEWEST);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > MAX_TEXT ? trimmed.substring(0, MAX_TEXT) : trimmed;
    }
}
