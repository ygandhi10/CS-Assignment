package com.enrollment.service;

import com.enrollment.domain.Learner;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pure, stateless, non-blocking prerequisite evaluator.
 */
public class PrerequisiteEvaluator {

    public boolean isEligible(Learner learner, Set<String> requiredPrerequisites) {
        Objects.requireNonNull(learner, "learner must not be null");
        Objects.requireNonNull(requiredPrerequisites, "requiredPrerequisites must not be null");
        return learner.completedCourses().containsAll(requiredPrerequisites);
    }

    public Set<String> missingPrerequisites(Learner learner, Set<String> requiredPrerequisites) {
        Objects.requireNonNull(learner, "learner must not be null");
        Objects.requireNonNull(requiredPrerequisites, "requiredPrerequisites must not be null");
        Set<String> missing = requiredPrerequisites.stream()
                .filter(course -> !learner.completedCourses().contains(course))
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return java.util.Collections.unmodifiableSet(missing);
    }
}
