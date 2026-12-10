package com.mlops.modellifecycle.domain;

import java.util.List;

/** One page of models and how many models match in all, so a screen can say "21-40 of 1,234". */
public record ModelPage(List<ModelItem> items, long total) {
}
