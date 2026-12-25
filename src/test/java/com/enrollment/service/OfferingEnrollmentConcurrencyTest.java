package com.enrollment.service;

import com.enrollment.domain.CourseOfferingConfig;
import com.enrollment.domain.EnrollResult;
import com.enrollment.domain.Learner;
import com.enrollment.domain.OfferingSnapshot;
import com.enrollment.repository.InMemoryLearnerRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class OfferingEnrollmentConcurrencyTest {

    @Test
    void concurrentEnrollBurstRespectsCapacityUniquenessAndWaitlistCounts() throws Exception {
        int capacity = 5;
        int totalLearners = 25;
        Set<String> prereqs = Set.of("CS-101", "CS-201");

        InMemoryLearnerRepository repository = new InMemoryLearnerRepository();
        for (int i = 1; i <= totalLearners; i++) {
            repository.save(new Learner("L-" + i, prereqs));
        }
        OfferingEnrollmentService service = new OfferingEnrollmentService(
                new CourseOfferingConfig("CONC-101", capacity, prereqs),
                repository,
                new PrerequisiteEvaluator()
        );

        AtomicInteger enrolledOutcomes = new AtomicInteger();
        AtomicInteger waitlistedOutcomes = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(totalLearners);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(totalLearners)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 1; i <= totalLearners; i++) {
                String learnerId = "L-" + i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    EnrollResult result = service.enroll(learnerId);
                    if (result instanceof EnrollResult.Enrolled) {
                        enrolledOutcomes.incrementAndGet();
                    } else if (result instanceof EnrollResult.Waitlisted) {
                        waitlistedOutcomes.incrementAndGet();
                    } else {
                        throw new AssertionError("Unexpected enroll outcome: " + result);
                    }
                    return null;
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(enrolledOutcomes.get()).isEqualTo(capacity);
        assertThat(waitlistedOutcomes.get()).isEqualTo(totalLearners - capacity);

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledCount()).isEqualTo(capacity);
        assertThat(snapshot.availableSeats()).isZero();
        assertThat(snapshot.waitlistLearnerIds()).hasSize(totalLearners - capacity);
        assertInvariants(snapshot, capacity, repository, prereqs);
    }

    @Test
    void concurrentDuplicateEnrollWhenSeatOpenProducesOneEnrolledAndElevenAlreadyEnrolled() throws Exception {
        int threads = 12;
        int capacity = 2;
        Set<String> prereqs = Set.of("CS-101", "CS-201");

        InMemoryLearnerRepository repository = new InMemoryLearnerRepository(
                List.of(new Learner("L-1", prereqs))
        );
        OfferingEnrollmentService service = new OfferingEnrollmentService(
                new CourseOfferingConfig("CONC-DUP-OPEN", capacity, prereqs),
                repository,
                new PrerequisiteEvaluator()
        );

        AtomicInteger enrolled = new AtomicInteger();
        AtomicInteger alreadyEnrolled = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    EnrollResult result = service.enroll("L-1");
                    switch (result) {
                        case EnrollResult.Enrolled e -> enrolled.incrementAndGet();
                        case EnrollResult.AlreadyEnrolled ae -> alreadyEnrolled.incrementAndGet();
                        default -> throw new AssertionError("Unexpected enroll outcome: " + result);
                    }
                    return null;
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(enrolled.get()).isEqualTo(1);
        assertThat(alreadyEnrolled.get()).isEqualTo(11);

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledCount()).isEqualTo(1);
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("L-1");
        assertThat(snapshot.waitlistLearnerIds()).isEmpty();
        assertInvariants(snapshot, capacity, repository, prereqs);
    }

    @Test
    void concurrentDuplicateEnrollWhenFullProducesOneWaitlistedAndElevenAlreadyWaitlisted() throws Exception {
        int threads = 12;
        int capacity = 1;
        Set<String> prereqs = Set.of("CS-101", "CS-201");

        InMemoryLearnerRepository repository = new InMemoryLearnerRepository(List.of(
                new Learner("FILLER", prereqs),
                new Learner("L-1", prereqs)
        ));
        OfferingEnrollmentService service = new OfferingEnrollmentService(
                new CourseOfferingConfig("CONC-DUP-FULL", capacity, prereqs),
                repository,
                new PrerequisiteEvaluator()
        );
        assertThat(service.enroll("FILLER")).isInstanceOf(EnrollResult.Enrolled.class);

        AtomicInteger waitlistedPos1 = new AtomicInteger();
        AtomicInteger alreadyWaitlistedPos1 = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    EnrollResult result = service.enroll("L-1");
                    switch (result) {
                        case EnrollResult.Waitlisted w -> {
                            assertThat(w.position()).isEqualTo(1);
                            waitlistedPos1.incrementAndGet();
                        }
                        case EnrollResult.AlreadyWaitlisted aw -> {
                            assertThat(aw.position()).isEqualTo(1);
                            alreadyWaitlistedPos1.incrementAndGet();
                        }
                        default -> throw new AssertionError("Unexpected enroll outcome: " + result);
                    }
                    return null;
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(waitlistedPos1.get()).isEqualTo(1);
        assertThat(alreadyWaitlistedPos1.get()).isEqualTo(11);

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledCount()).isEqualTo(1);
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("FILLER");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("L-1");
        assertInvariants(snapshot, capacity, repository, prereqs);
    }

    @Test
    void concurrentMixedEnrollDropAndSnapshotPreserveAllInvariants() throws Exception {
        int capacity = 3;
        int totalLearners = 15;
        int workers = 12;
        Set<String> prereqs = Set.of("CS-101", "CS-201");

        InMemoryLearnerRepository repository = new InMemoryLearnerRepository();
        for (int i = 1; i <= totalLearners; i++) {
            repository.save(new Learner("L-" + i, prereqs));
        }
        OfferingEnrollmentService service = new OfferingEnrollmentService(
                new CourseOfferingConfig("CONC-202", capacity, prereqs),
                repository,
                new PrerequisiteEvaluator()
        );

        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = new CopyOnWriteArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(workers)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int w = 0; w < workers; w++) {
                int workerId = w;
                futures.add(executor.submit(() -> {
                    try {
                        ready.countDown();
                        start.await();
                        for (int step = 0; step < 50; step++) {
                            String learnerId = "L-" + (((workerId * 7 + step) % totalLearners) + 1);
                            if (step % 3 == 0) {
                                service.drop(learnerId);
                            } else {
                                service.enroll(learnerId);
                            }
                            if (step % 5 == 0) {
                                OfferingSnapshot mid = service.snapshot();
                                assertInvariants(mid, capacity, repository, prereqs);
                            }
                        }
                    } catch (Throwable t) {
                        errors.add(t);
                    }
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        }

        assertThat(errors).isEmpty();
        assertInvariants(service.snapshot(), capacity, repository, prereqs);
    }

    private static void assertInvariants(
            OfferingSnapshot snapshot,
            int capacity,
            InMemoryLearnerRepository repository,
            Set<String> prereqs
    ) {
        List<String> enrolled = snapshot.enrolledLearnerIds();
        List<String> waitlist = snapshot.waitlistLearnerIds();

        // Capacity bound and snapshot consistency.
        assertThat(snapshot.enrolledCount()).isEqualTo(enrolled.size());
        assertThat(snapshot.enrolledCount()).isBetween(0, capacity);
        assertThat(snapshot.availableSeats()).isEqualTo(capacity - snapshot.enrolledCount());

        // Uniqueness within each set and disjointness across sets.
        Set<String> enrolledSet = new HashSet<>(enrolled);
        Set<String> waitlistSet = new HashSet<>(waitlist);
        assertThat(enrolledSet).hasSize(enrolled.size());
        assertThat(waitlistSet).hasSize(waitlist.size());
        assertThat(Collections.disjoint(enrolledSet, waitlistSet))
                .as("enrolled and waitlist sets must be disjoint: enrolled=%s waitlist=%s", enrolledSet, waitlistSet)
                .isTrue();

        // Work-conserving (Skip-and-Retain): if seats are open, no currently eligible learner waits.
        if (enrolled.size() < capacity) {
            PrerequisiteEvaluator evaluator = new PrerequisiteEvaluator();
            for (String waitingId : waitlist) {
                boolean eligible = repository.findById(waitingId)
                        .map(l -> evaluator.isEligible(l, prereqs))
                        .orElse(false);
                assertThat(eligible)
                        .as("Eligible learner %s should not remain waitlisted when seats are open", waitingId)
                        .isFalse();
            }
        }
    }
}
