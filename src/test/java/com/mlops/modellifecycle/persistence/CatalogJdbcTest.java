package com.mlops.modellifecycle.persistence;

import com.mlops.modellifecycle.domain.CatalogItem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class CatalogJdbcTest {

    @Autowired
    CatalogJdbc catalog;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void theApplicationStartsWithTheSnapshotLoaded() {
        assertTrue(catalog.findAll().size() >= 100, "expected the Hugging Face snapshot to be loaded");
    }

    @Test
    void itemsAreMostDownloadedFirstAndHaveTheirFacts() {
        List<CatalogItem> items = catalog.findAll();

        for (int i = 1; i < items.size(); i++) {
            assertTrue(items.get(i - 1).downloads() >= items.get(i).downloads(), "order at " + i);
        }
        CatalogItem top = items.get(0);
        assertTrue(top.hfId().contains("/"), top.hfId());
        assertFalse(top.name().isBlank());
        assertTrue(top.downloads() > 0);
        assertTrue(top.createdAt() != null && top.lastModified() != null);
    }

    @Test
    void theSnapshotCoversManyTasksAndLicenses() {
        List<CatalogItem> items = catalog.findAll();

        Set<String> tasks = items.stream().map(CatalogItem::task).collect(Collectors.toSet());
        assertTrue(tasks.size() >= 10, "tasks: " + tasks);
        assertTrue(items.stream().anyMatch(i -> i.license() != null), "some license is known");
        assertTrue(items.stream().anyMatch(i -> i.parameters() != null), "some parameter count is known");
        assertTrue(items.stream().anyMatch(i -> !i.tags().isEmpty()), "some tags are known");
    }

    @Test
    void loadingTheSnapshotAgainChangesNothing() {
        int before = jdbc.queryForObject("SELECT count(*) FROM catalog_model", Integer.class);

        new ResourceDatabasePopulator(new ClassPathResource("db/catalog.sql")).execute(dataSource);

        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM catalog_model", Integer.class));
    }
}
