package com.enrollment.domain;

import java.util.Objects;
import java.util.Set;

/**
 * Immutable configuration for a single course offering.
 */
public record CourseOfferingConfig(
        String offeringId,
        int capacity,
        Set<String> requiredPrerequisites
) {

    public CourseOfferingConfig {
        if (offeringId == null || offeringId.trim().isEmpty()) {
            throw new IllegalArgumentException("offeringId must not be null or blank");
        }
        offeringId = offeringId.trim();
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be greater than 0");
        }
        Objects.requireNonNull(requiredPrerequisites, "requiredPrerequisites must not be null");
        requiredPrerequisites = Set.copyOf(requiredPrerequisites);
    }
}
