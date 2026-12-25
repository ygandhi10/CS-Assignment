package com.enrollment.service;

import com.enrollment.domain.CourseOfferingConfig;
import com.enrollment.domain.DropResult;
import com.enrollment.domain.EnrollResult;
import com.enrollment.domain.Learner;
import com.enrollment.domain.OfferingSnapshot;
import com.enrollment.repository.InMemoryLearnerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OfferingEnrollmentServiceTest {

    private static final Set<String> PREREQS = Set.of("CS-101", "CS-201");

    private InMemoryLearnerRepository repository;
    private OfferingEnrollmentService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryLearnerRepository(List.of(
                new Learner("A-1", Set.of("CS-101", "CS-201")),
                new Learner("A-2", Set.of("CS-101", "CS-201", "CS-205")),
                new Learner("A-3", Set.of("CS-101", "CS-201")),
                new Learner("A-4", Set.of("CS-101", "CS-201")),
                new Learner("A-5", Set.of("CS-101", "CS-201")),
                new Learner("NO-201", Set.of("CS-101")),
                new Learner("NO-101", Set.of("CS-201")),
                new Learner("NO-BOTH", Set.of())
        ));
        CourseOfferingConfig config = new CourseOfferingConfig("TEST-101", 2, PREREQS);
        service = new OfferingEnrollmentService(config, repository, new PrerequisiteEvaluator());
    }

    @Test
    void enrollSucceedsWhenCapacityAvailableAndPreservesOrder() {
        assertThat(service.enroll("A-1")).isEqualTo(new EnrollResult.Enrolled("A-1", 1, 2));
        assertThat(service.enroll("  A-2  ")).isEqualTo(new EnrollResult.Enrolled("A-2", 2, 2));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.offeringId()).isEqualTo("TEST-101");
        assertThat(snapshot.capacity()).isEqualTo(2);
        assertThat(snapshot.enrolledCount()).isEqualTo(2);
        assertThat(snapshot.availableSeats()).isEqualTo(0);
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-1", "A-2");
        assertThat(snapshot.waitlistLearnerIds()).isEmpty();
    }

    @Test
    void enrollAddsEligibleLearnersToFifoWaitlistWhenFull() {
        assertThat(service.enroll("A-1")).isInstanceOf(EnrollResult.Enrolled.class);
        assertThat(service.enroll("A-2")).isInstanceOf(EnrollResult.Enrolled.class);

        assertThat(service.enroll("A-3")).isEqualTo(new EnrollResult.Waitlisted("A-3", 1));
        assertThat(service.enroll("A-4")).isEqualTo(new EnrollResult.Waitlisted("A-4", 2));
        assertThat(service.enroll("A-5")).isEqualTo(new EnrollResult.Waitlisted("A-5", 3));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-1", "A-2");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-3", "A-4", "A-5");
    }

    @Test
    void duplicateEnrollRequestsDoNotCreateDuplicatesOrChangeWaitlistPosition() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");
        service.enroll("A-4");

        assertThat(service.enroll("A-1")).isEqualTo(new EnrollResult.AlreadyEnrolled("A-1"));
        assertThat(service.enroll(" A-1 ")).isEqualTo(new EnrollResult.AlreadyEnrolled("A-1"));
        assertThat(service.enroll("A-3")).isEqualTo(new EnrollResult.AlreadyWaitlisted("A-3", 1));
        assertThat(service.enroll(" A-4 ")).isEqualTo(new EnrollResult.AlreadyWaitlisted("A-4", 2));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-1", "A-2");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-3", "A-4");
    }

    @Test
    void learnerIdsAreCaseSensitive() {
        assertThat(service.enroll("a-1")).isEqualTo(new EnrollResult.LearnerNotFound("a-1"));
        assertThat(service.snapshot().enrolledLearnerIds()).isEmpty();
    }

    @Test
    void dropEnrolledPromotesEarliestEligibleWaitlistedLearner() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");
        service.enroll("A-4");
        service.enroll("A-5");

        DropResult dropResult = service.drop("A-1");
        assertThat(dropResult).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.of("A-3")));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-2", "A-3");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-4", "A-5");
        assertThat(snapshot.availableSeats()).isZero();
    }

    @Test
    void dropEnrolledWithEmptyWaitlistOpensSeatWithoutPromotion() {
        service.enroll("A-1");

        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.empty()));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledCount()).isZero();
        assertThat(snapshot.availableSeats()).isEqualTo(2);
        assertThat(snapshot.enrolledLearnerIds()).isEmpty();
    }

    @Test
    void prerequisiteFailuresRejectEnrollmentAndNeverWaitlist() {
        service.enroll("A-1");
        service.enroll("A-2");

        assertThat(service.enroll("NO-201"))
                .isEqualTo(new EnrollResult.PrerequisiteNotMet("NO-201", Set.of("CS-201")));
        assertThat(service.enroll("NO-101"))
                .isEqualTo(new EnrollResult.PrerequisiteNotMet("NO-101", Set.of("CS-101")));
        assertThat(service.enroll("NO-BOTH"))
                .isEqualTo(new EnrollResult.PrerequisiteNotMet("NO-BOTH", Set.of("CS-101", "CS-201")));

        assertThat(service.snapshot().waitlistLearnerIds()).isEmpty();
    }

    @Test
    void skipAndRetainSkipsIneligibleWaitlistedLearnerInPlaceAndPromotesNextEligible() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");
        service.enroll("A-4");
        service.enroll("A-5");

        // A-3 loses eligibility while waiting; A-4 is removed from repository while waiting.
        repository.save(new Learner("A-3", Set.of("CS-101")));
        repository.remove("A-4");

        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.of("A-5")));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-2", "A-5");
        // Both skipped learners remain in original FIFO order.
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-3", "A-4");
        assertThat(snapshot.availableSeats()).isZero();
    }

    @Test
    void skipAndRetainLeavesSeatOpenWhenNoWaitlistedLearnerIsEligible() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");

        repository.save(new Learner("A-3", Set.of()));

        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.empty()));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-2");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-3");
        assertThat(snapshot.availableSeats()).isEqualTo(1);
    }

    @Test
    void skippedLearnerWhoRegainsEligibilityIsPromotedOnNextDrop() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");
        service.enroll("A-4");

        repository.save(new Learner("A-3", Set.of("CS-101")));
        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.of("A-4")));
        assertThat(service.snapshot().waitlistLearnerIds()).containsExactly("A-3");

        // Restore eligibility for A-3; next drop promotes A-3.
        repository.save(new Learner("A-3", Set.of("CS-101", "CS-201")));
        assertThat(service.drop("A-2")).isEqualTo(new DropResult.DroppedFromCourse("A-2", Optional.of("A-3")));
        assertThat(service.snapshot().enrolledLearnerIds()).containsExactly("A-4", "A-3");
        assertThat(service.snapshot().waitlistLearnerIds()).isEmpty();
    }

    @Test
    void enrolledLearnerWhoseRecordIsRemovedIsNotEvictedAndCanStillDrop() {
        service.enroll("A-1");
        service.enroll("A-2");
        repository.remove("A-1");

        assertThat(service.snapshot().enrolledLearnerIds()).containsExactly("A-1", "A-2");
        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.empty()));
        assertThat(service.snapshot().enrolledLearnerIds()).containsExactly("A-2");
    }

    @Test
    void dropWaitlistedLearnerRemovesFromQueueWithoutPromoting() {
        service.enroll("A-1");
        service.enroll("A-2");
        service.enroll("A-3");
        service.enroll("A-4");
        service.enroll("A-5");

        assertThat(service.drop("A-4")).isEqualTo(new DropResult.DroppedFromWaitlist("A-4"));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-1", "A-2");
        assertThat(snapshot.waitlistLearnerIds()).containsExactly("A-3", "A-5");
    }

    @Test
    void repeatedAndUnknownDropsReturnClearResultsWithoutCorruptingState() {
        service.enroll("A-1");

        assertThat(service.drop("A-1")).isEqualTo(new DropResult.DroppedFromCourse("A-1", Optional.empty()));
        assertThat(service.drop("A-1")).isEqualTo(new DropResult.NotActive("A-1"));
        assertThat(service.drop("A-2")).isEqualTo(new DropResult.NotActive("A-2"));
        assertThat(service.drop("UNKNOWN")).isEqualTo(new DropResult.LearnerNotFound("UNKNOWN"));

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledCount()).isZero();
        assertThat(snapshot.availableSeats()).isEqualTo(2);
        assertThat(snapshot.waitlistLearnerIds()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void invalidLearnerIdsDoNotMutateState(String invalidId) {
        service.enroll("A-1");

        assertThat(service.enroll(invalidId)).isInstanceOf(EnrollResult.InvalidRequest.class);
        assertThat(service.drop(invalidId)).isInstanceOf(DropResult.InvalidRequest.class);

        OfferingSnapshot snapshot = service.snapshot();
        assertThat(snapshot.enrolledLearnerIds()).containsExactly("A-1");
        assertThat(snapshot.waitlistLearnerIds()).isEmpty();
    }

    @Test
    void prerequisiteEvaluatorReturnsSortedImmutableMissingPrerequisites() {
        PrerequisiteEvaluator evaluator = new PrerequisiteEvaluator();
        Learner learner = new Learner("X-1", Set.of());

        Set<String> missing = evaluator.missingPrerequisites(learner, Set.of("CS-201", "CS-101", "CS-150"));
        assertThat(missing).containsExactly("CS-101", "CS-150", "CS-201");
        assertThatThrownBy(() -> missing.add("CS-300")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void configRejectsInvalidCapacityAndBlankOfferingId() {
        assertThatThrownBy(() -> new CourseOfferingConfig(" ", 2, PREREQS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CourseOfferingConfig("TEST-101", 0, PREREQS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CourseOfferingConfig("TEST-101", -1, PREREQS))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
