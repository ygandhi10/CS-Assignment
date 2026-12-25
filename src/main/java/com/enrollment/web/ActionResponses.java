package com.enrollment.web;

import java.util.List;

/**
 * Outcome-specific HTTP response payloads for enroll and drop actions.
 * Dedicated records avoid leaking unrelated null fields while keeping
 * {@code promotedLearnerId} explicitly present (as {@code null} when none) on course drops.
 */
public final class ActionResponses {

    private ActionResponses() {
    }

    public record EnrolledResponse(String outcome, String learnerId, int enrolledCount, int capacity) {
    }

    public record WaitlistedResponse(String outcome, String learnerId, int waitlistPosition) {
    }

    public record LearnerOutcomeResponse(String outcome, String learnerId) {
    }

    public record PrerequisiteNotMetResponse(String outcome, String learnerId, List<String> missingPrerequisites) {
    }

    public record DroppedFromCourseResponse(String outcome, String learnerId, String promotedLearnerId) {
    }

    public record InvalidRequestResponse(String outcome, String message) {
    }
}
