package com.enrollment.repository;

import com.enrollment.domain.Learner;

import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory {@link LearnerRepository}.
 * Mutable helpers ({@link #save}, {@link #remove}) support runtime seeding and isolated unit tests
 * that simulate eligibility changes between waitlist join and promotion.
 */
public class InMemoryLearnerRepository implements LearnerRepository {

    private final ConcurrentHashMap<String, Learner> learners = new ConcurrentHashMap<>();

    public InMemoryLearnerRepository() {
    }

    public InMemoryLearnerRepository(Collection<Learner> initialLearners) {
        Objects.requireNonNull(initialLearners, "initialLearners must not be null");
        for (Learner learner : initialLearners) {
            save(learner);
        }
    }

    @Override
    public Optional<Learner> findById(String learnerId) {
        if (learnerId == null) {
            return Optional.empty();
        }
        String normalized = learnerId.trim();
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(learners.get(normalized));
    }

    public void save(Learner learner) {
        Objects.requireNonNull(learner, "learner must not be null");
        learners.put(learner.learnerId(), learner);
    }

    public void remove(String learnerId) {
        if (learnerId == null) {
            return;
        }
        String normalized = learnerId.trim();
        if (!normalized.isEmpty()) {
            learners.remove(normalized);
        }
    }
}
