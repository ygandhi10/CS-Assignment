package com.enrollment.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable point-in-time snapshot of an offering's enrollment and waitlist state.
 */
public record OfferingSnapshot(
        String offeringId,
        int capacity,
        int enrolledCount,
        int availableSeats,
        Set<String> requiredPrerequisites,
        List<String> enrolledLearnerIds,
        List<String> waitlistLearnerIds
) {

    public OfferingSnapshot {
        Objects.requireNonNull(offeringId, "offeringId must not be null");
        Objects.requireNonNull(requiredPrerequisites, "requiredPrerequisites must not be null");
        Objects.requireNonNull(enrolledLearnerIds, "enrolledLearnerIds must not be null");
        Objects.requireNonNull(waitlistLearnerIds, "waitlistLearnerIds must not be null");
        requiredPrerequisites = Set.copyOf(requiredPrerequisites);
        enrolledLearnerIds = List.copyOf(enrolledLearnerIds);
        waitlistLearnerIds = List.copyOf(waitlistLearnerIds);
    }
}
