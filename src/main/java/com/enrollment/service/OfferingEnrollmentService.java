package com.enrollment.service;

import com.enrollment.domain.CourseOfferingConfig;
import com.enrollment.domain.DropResult;
import com.enrollment.domain.EnrollResult;
import com.enrollment.domain.Learner;
import com.enrollment.domain.OfferingSnapshot;
import com.enrollment.repository.LearnerRepository;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Pure, thread-safe enrollment, drop, and FIFO waitlist promotion service for a single offering.
 * Uses a single fair {@link ReentrantLock} to keep compound invariants atomic and prevent starvation
 * under contention, and {@link LinkedHashSet} for deterministic enrolled and FIFO waitlist order.
 */
public class OfferingEnrollmentService {

    private final CourseOfferingConfig config;
    private final LearnerRepository learnerRepository;
    private final PrerequisiteEvaluator prerequisiteEvaluator;

    private final ReentrantLock lock = new ReentrantLock(true);
    private final LinkedHashSet<String> enrolled = new LinkedHashSet<>();
    private final LinkedHashSet<String> waitlist = new LinkedHashSet<>();

    public OfferingEnrollmentService(
            CourseOfferingConfig config,
            LearnerRepository learnerRepository,
            PrerequisiteEvaluator prerequisiteEvaluator
    ) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.learnerRepository = Objects.requireNonNull(learnerRepository, "learnerRepository must not be null");
        this.prerequisiteEvaluator = Objects.requireNonNull(prerequisiteEvaluator, "prerequisiteEvaluator must not be null");
    }

    public EnrollResult enroll(String rawLearnerId) {
        String learnerId = normalizeLearnerId(rawLearnerId);
        if (learnerId == null) {
            return new EnrollResult.InvalidRequest("learnerId must not be null or blank");
        }

        lock.lock();
        try {
            if (enrolled.contains(learnerId)) {
                return new EnrollResult.AlreadyEnrolled(learnerId);
            }
            if (waitlist.contains(learnerId)) {
                return new EnrollResult.AlreadyWaitlisted(learnerId, positionOf(learnerId));
            }

            Optional<Learner> learnerOpt = learnerRepository.findById(learnerId);
            if (learnerOpt.isEmpty()) {
                return new EnrollResult.LearnerNotFound(learnerId);
            }

            Learner learner = learnerOpt.get();
            if (!prerequisiteEvaluator.isEligible(learner, config.requiredPrerequisites())) {
                return new EnrollResult.PrerequisiteNotMet(
                        learnerId,
                        prerequisiteEvaluator.missingPrerequisites(learner, config.requiredPrerequisites())
                );
            }

            if (enrolled.size() < config.capacity()) {
                enrolled.add(learnerId);
                return new EnrollResult.Enrolled(learnerId, enrolled.size(), config.capacity());
            }

            waitlist.add(learnerId);
            return new EnrollResult.Waitlisted(learnerId, waitlist.size());
        } finally {
            lock.unlock();
        }
    }

    public DropResult drop(String rawLearnerId) {
        String learnerId = normalizeLearnerId(rawLearnerId);
        if (learnerId == null) {
            return new DropResult.InvalidRequest("learnerId must not be null or blank");
        }

        lock.lock();
        try {
            // Check active sets before repository lookup so active learners can always drop.
            if (waitlist.remove(learnerId)) {
                return new DropResult.DroppedFromWaitlist(learnerId);
            }
            if (enrolled.remove(learnerId)) {
                Optional<String> promotedLearnerId = promoteNextEligible();
                return new DropResult.DroppedFromCourse(learnerId, promotedLearnerId);
            }

            if (learnerRepository.findById(learnerId).isEmpty()) {
                return new DropResult.LearnerNotFound(learnerId);
            }
            return new DropResult.NotActive(learnerId);
        } finally {
            lock.unlock();
        }
    }

    public OfferingSnapshot snapshot() {
        lock.lock();
        try {
            int enrolledCount = enrolled.size();
            return new OfferingSnapshot(
                    config.offeringId(),
                    config.capacity(),
                    enrolledCount,
                    config.capacity() - enrolledCount,
                    config.requiredPrerequisites(),
                    List.copyOf(enrolled),
                    List.copyOf(waitlist)
            );
        } finally {
            lock.unlock();
        }
    }

    /**
     * Scans the waitlist in strict FIFO order under the held lock.
     * Ineligible or missing learners are skipped in place (retained at their existing position).
     */
    private Optional<String> promoteNextEligible() {
        Iterator<String> iterator = waitlist.iterator();
        while (iterator.hasNext()) {
            String candidateId = iterator.next();
            Optional<Learner> candidateOpt = learnerRepository.findById(candidateId);
            if (candidateOpt.isPresent()
                    && prerequisiteEvaluator.isEligible(candidateOpt.get(), config.requiredPrerequisites())) {
                iterator.remove();
                enrolled.add(candidateId);
                return Optional.of(candidateId);
            }
        }
        return Optional.empty();
    }

    private int positionOf(String learnerId) {
        int position = 1;
        for (String id : waitlist) {
            if (id.equals(learnerId)) {
                return position;
            }
            position++;
        }
        throw new IllegalStateException("Waitlisted learner not found while computing position: " + learnerId);
    }

    private static String normalizeLearnerId(String rawLearnerId) {
        if (rawLearnerId == null) {
            return null;
        }
        String trimmed = rawLearnerId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
