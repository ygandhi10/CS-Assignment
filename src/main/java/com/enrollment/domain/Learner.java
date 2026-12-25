package com.enrollment.domain;

import java.util.Objects;
import java.util.Set;

/**
 * Immutable learner record carrying completed course identifiers.
 */
public record Learner(String learnerId, Set<String> completedCourses) {

    public Learner {
        if (learnerId == null || learnerId.trim().isEmpty()) {
            throw new IllegalArgumentException("learnerId must not be null or blank");
        }
        learnerId = learnerId.trim();
        Objects.requireNonNull(completedCourses, "completedCourses must not be null");
        completedCourses = Set.copyOf(completedCourses);
    }
}
