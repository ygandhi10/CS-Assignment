package com.enrollment.domain;

import java.util.Set;

/**
 * Exhaustive domain outcomes for attempting to enroll a learner into the offering.
 */
public sealed interface EnrollResult permits
        EnrollResult.Enrolled,
        EnrollResult.Waitlisted,
        EnrollResult.AlreadyEnrolled,
        EnrollResult.AlreadyWaitlisted,
        EnrollResult.PrerequisiteNotMet,
        EnrollResult.LearnerNotFound,
        EnrollResult.InvalidRequest {

    record Enrolled(String learnerId, int enrolledCount, int capacity) implements EnrollResult {
    }

    record Waitlisted(String learnerId, int position) implements EnrollResult {
    }

    record AlreadyEnrolled(String learnerId) implements EnrollResult {
    }

    record AlreadyWaitlisted(String learnerId, int position) implements EnrollResult {
    }

    record PrerequisiteNotMet(String learnerId, Set<String> missingPrerequisites) implements EnrollResult {
        public PrerequisiteNotMet {
            missingPrerequisites = Set.copyOf(missingPrerequisites);
        }
    }

    record LearnerNotFound(String learnerId) implements EnrollResult {
    }

    record InvalidRequest(String reason) implements EnrollResult {
    }
}
