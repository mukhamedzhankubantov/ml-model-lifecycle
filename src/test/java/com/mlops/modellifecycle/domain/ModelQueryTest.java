package com.mlops.modellifecycle.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelQueryTest {

    @Test
    void blankTextAndOwnerBecomeNoFilterAtAll() {
        ModelQuery query = new ModelQuery(null, "   ", "", null);

        assertNull(query.text());
        assertNull(query.owner());
    }

    @Test
    void textAndOwnerAreTrimmed() {
        ModelQuery query = new ModelQuery(null, "  churn ", " aigerim\t", ModelSort.NAME);

        assertEquals("churn", query.text());
        assertEquals("aigerim", query.owner());
    }

    @Test
    void aMissingOrderIsNewestFirst() {
        assertEquals(ModelSort.NEWEST, new ModelQuery(null, null, null, null).sort());
        assertEquals(ModelSort.NEWEST, ModelQuery.everything().sort());
    }

    @Test
    void aVeryLongTextIsCutSoTheDatabaseIsNeverAskedForAnEssay() {
        ModelQuery query = new ModelQuery(null, "x".repeat(5_000), null, null);

        assertEquals(ModelQuery.MAX_TEXT, query.text().length());
    }

    @Test
    void theStatusIsKept() {
        assertEquals(ModelStatus.REJECTED, new ModelQuery(ModelStatus.REJECTED, null, null, null).status());
    }
}
