package com.enrollment.domain;

import java.util.Optional;

/**
 * Exhaustive domain outcomes for attempting to drop a learner from the offering or waitlist.
 */
public sealed interface DropResult permits
        DropResult.DroppedFromCourse,
        DropResult.DroppedFromWaitlist,
        DropResult.NotActive,
        DropResult.LearnerNotFound,
        DropResult.InvalidRequest {

    record DroppedFromCourse(String learnerId, Optional<String> promotedLearnerId) implements DropResult {
        public DroppedFromCourse {
            promotedLearnerId = promotedLearnerId == null ? Optional.empty() : promotedLearnerId;
        }
    }

    record DroppedFromWaitlist(String learnerId) implements DropResult {
    }

    record NotActive(String learnerId) implements DropResult {
    }

    record LearnerNotFound(String learnerId) implements DropResult {
    }

    record InvalidRequest(String reason) implements DropResult {
    }
}
