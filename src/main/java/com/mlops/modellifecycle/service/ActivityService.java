package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.ActivityEntry;
import com.mlops.modellifecycle.persistence.ModelEventJdbc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ActivityService {
    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 500;

    private final ModelEventJdbc events;

    public ActivityService(ModelEventJdbc events) {
        this.events = events;
    }

    /** The limit is kept between 1 and 500, so one request can never pull the whole history. */
    @Transactional(readOnly = true)
    public List<ActivityEntry> recent(int limit) {
        return events.findRecent(Math.max(1, Math.min(limit, MAX_LIMIT)));
    }
}
