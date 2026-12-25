package com.enrollment.repository;

import com.enrollment.domain.Learner;

import java.util.Optional;

/**
 * Read-only port for looking up learners and their completed courses.
 * Implementations called by the enrollment service must be fast, in-memory, and non-blocking
 * because lookups execute while the offering lock is held.
 */
public interface LearnerRepository {

    Optional<Learner> findById(String learnerId);
}
