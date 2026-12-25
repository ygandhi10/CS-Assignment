package com.enrollment.web;

import com.enrollment.domain.DropResult;
import com.enrollment.domain.EnrollResult;
import com.enrollment.domain.OfferingSnapshot;
import com.enrollment.service.OfferingEnrollmentService;
import com.enrollment.web.ActionResponses.DroppedFromCourseResponse;
import com.enrollment.web.ActionResponses.EnrolledResponse;
import com.enrollment.web.ActionResponses.InvalidRequestResponse;
import com.enrollment.web.ActionResponses.LearnerOutcomeResponse;
import com.enrollment.web.ActionResponses.PrerequisiteNotMetResponse;
import com.enrollment.web.ActionResponses.WaitlistedResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin HTTP adapter exposing the single-offering enrollment, drop, and snapshot endpoints.
 * Uses exhaustive Java 21 switch expressions on sealed domain results with no default branches.
 */
@RestController
@RequestMapping("/api/offering")
public class OfferingController {

    private final OfferingEnrollmentService enrollmentService;

    public OfferingController(OfferingEnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @PostMapping("/enroll")
    public ResponseEntity<?> enroll(@RequestBody(required = false) LearnerActionRequest request) {
        EnrollResult result = enrollmentService.enroll(request == null ? null : request.learnerId());
        return switch (result) {
            case EnrollResult.Enrolled e -> ResponseEntity.ok(
                    new EnrolledResponse("ENROLLED", e.learnerId(), e.enrolledCount(), e.capacity())
            );
            case EnrollResult.Waitlisted w -> ResponseEntity.ok(
                    new WaitlistedResponse("WAITLISTED", w.learnerId(), w.position())
            );
            case EnrollResult.InvalidRequest inv -> ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new InvalidRequestResponse("INVALID_REQUEST", inv.reason()));
            case EnrollResult.LearnerNotFound nf -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new LearnerOutcomeResponse("LEARNER_NOT_FOUND", nf.learnerId()));
            case EnrollResult.AlreadyEnrolled ae -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new LearnerOutcomeResponse("ALREADY_ENROLLED", ae.learnerId()));
            case EnrollResult.AlreadyWaitlisted aw -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new WaitlistedResponse("ALREADY_WAITLISTED", aw.learnerId(), aw.position()));
            case EnrollResult.PrerequisiteNotMet pm -> ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(new PrerequisiteNotMetResponse(
                            "PREREQUISITE_NOT_MET",
                            pm.learnerId(),
                            pm.missingPrerequisites().stream().sorted().toList()
                    ));
        };
    }

    @PostMapping("/drop")
    public ResponseEntity<?> drop(@RequestBody(required = false) LearnerActionRequest request) {
        DropResult result = enrollmentService.drop(request == null ? null : request.learnerId());
        return switch (result) {
            case DropResult.DroppedFromCourse dc -> ResponseEntity.ok(
                    new DroppedFromCourseResponse(
                            "DROPPED_FROM_COURSE",
                            dc.learnerId(),
                            dc.promotedLearnerId().orElse(null)
                    )
            );
            case DropResult.DroppedFromWaitlist dw -> ResponseEntity.ok(
                    new LearnerOutcomeResponse("DROPPED_FROM_WAITLIST", dw.learnerId())
            );
            case DropResult.InvalidRequest inv -> ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new InvalidRequestResponse("INVALID_REQUEST", inv.reason()));
            case DropResult.LearnerNotFound nf -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new LearnerOutcomeResponse("LEARNER_NOT_FOUND", nf.learnerId()));
            case DropResult.NotActive na -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new LearnerOutcomeResponse("NOT_ACTIVE", na.learnerId()));
        };
    }

    @GetMapping
    public ResponseEntity<OfferingSnapshot> getOffering() {
        return ResponseEntity.ok(enrollmentService.snapshot());
    }
}
