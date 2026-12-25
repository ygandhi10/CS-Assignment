package com.enrollment.web;

import com.enrollment.domain.DropResult;
import com.enrollment.domain.EnrollResult;
import com.enrollment.domain.OfferingSnapshot;
import com.enrollment.service.OfferingEnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = OfferingController.class)
@Import(OfferingExceptionHandler.class)
class OfferingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OfferingEnrollmentService enrollmentService;

    @Test
    void enrollReturns200WhenEnrolled() throws Exception {
        when(enrollmentService.enroll("L-101")).thenReturn(new EnrollResult.Enrolled("L-101", 1, 2));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("ENROLLED"))
                .andExpect(jsonPath("$.learnerId").value("L-101"))
                .andExpect(jsonPath("$.enrolledCount").value(1))
                .andExpect(jsonPath("$.capacity").value(2));
    }

    @Test
    void enrollReturns200WhenWaitlisted() throws Exception {
        when(enrollmentService.enroll("L-103")).thenReturn(new EnrollResult.Waitlisted("L-103", 1));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("WAITLISTED"))
                .andExpect(jsonPath("$.learnerId").value("L-103"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));
    }

    @Test
    void enrollReturns400ForInvalidRequestAndMissingOrMalformedBodies() throws Exception {
        when(enrollmentService.enroll(null))
                .thenReturn(new EnrollResult.InvalidRequest("learnerId must not be null or blank"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("learnerId must not be null or blank"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("learnerId must not be null or blank"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{malformed"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Request body is missing or malformed JSON"));
    }

    @Test
    void enrollReturns404WhenLearnerNotFound() throws Exception {
        when(enrollmentService.enroll("L-999")).thenReturn(new EnrollResult.LearnerNotFound("L-999"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-999\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.outcome").value("LEARNER_NOT_FOUND"))
                .andExpect(jsonPath("$.learnerId").value("L-999"));
    }

    @Test
    void enrollReturns409WhenAlreadyEnrolled() throws Exception {
        when(enrollmentService.enroll("L-101")).thenReturn(new EnrollResult.AlreadyEnrolled("L-101"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.outcome").value("ALREADY_ENROLLED"))
                .andExpect(jsonPath("$.learnerId").value("L-101"));
    }

    @Test
    void enrollReturns409WhenAlreadyWaitlisted() throws Exception {
        when(enrollmentService.enroll("L-103")).thenReturn(new EnrollResult.AlreadyWaitlisted("L-103", 2));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-103\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.outcome").value("ALREADY_WAITLISTED"))
                .andExpect(jsonPath("$.learnerId").value("L-103"))
                .andExpect(jsonPath("$.waitlistPosition").value(2));
    }

    @Test
    void enrollReturns422WithSortedMissingPrerequisites() throws Exception {
        when(enrollmentService.enroll("L-110"))
                .thenReturn(new EnrollResult.PrerequisiteNotMet("L-110", Set.of("CS-201", "CS-101")));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-110\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.outcome").value("PREREQUISITE_NOT_MET"))
                .andExpect(jsonPath("$.learnerId").value("L-110"))
                .andExpect(jsonPath("$.missingPrerequisites", contains("CS-101", "CS-201")));
    }

    @Test
    void dropReturns200WithPromotedLearnerWhenCourseDropPromotes() throws Exception {
        when(enrollmentService.drop("L-101"))
                .thenReturn(new DropResult.DroppedFromCourse("L-101", Optional.of("L-103")));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DROPPED_FROM_COURSE"))
                .andExpect(jsonPath("$.learnerId").value("L-101"))
                .andExpect(jsonPath("$.promotedLearnerId").value("L-103"));
    }

    @Test
    void dropReturns200WithExplicitNullPromotedLearnerWhenNoPromotionOccurs() throws Exception {
        when(enrollmentService.drop("L-101"))
                .thenReturn(new DropResult.DroppedFromCourse("L-101", Optional.empty()));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DROPPED_FROM_COURSE"))
                .andExpect(jsonPath("$.learnerId").value("L-101"))
                .andExpect(content().string(containsString("\"promotedLearnerId\":null")));
    }

    @Test
    void dropReturns200WhenDroppedFromWaitlist() throws Exception {
        when(enrollmentService.drop("L-103")).thenReturn(new DropResult.DroppedFromWaitlist("L-103"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DROPPED_FROM_WAITLIST"))
                .andExpect(jsonPath("$.learnerId").value("L-103"));
    }

    @Test
    void dropReturns400ForInvalidRequestAndMissingOrMalformedBodies() throws Exception {
        when(enrollmentService.drop(null))
                .thenReturn(new DropResult.InvalidRequest("learnerId must not be null or blank"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.outcome").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Request body is missing or malformed JSON"));
    }

    @Test
    void dropReturns404WhenLearnerNotFound() throws Exception {
        when(enrollmentService.drop("L-999")).thenReturn(new DropResult.LearnerNotFound("L-999"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-999\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.outcome").value("LEARNER_NOT_FOUND"))
                .andExpect(jsonPath("$.learnerId").value("L-999"));
    }

    @Test
    void dropReturns409WhenLearnerNotActive() throws Exception {
        when(enrollmentService.drop("L-105")).thenReturn(new DropResult.NotActive("L-105"));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-105\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.outcome").value("NOT_ACTIVE"))
                .andExpect(jsonPath("$.learnerId").value("L-105"));
    }

    @Test
    void getOfferingReturns200WithSnapshot() throws Exception {
        OfferingSnapshot snapshot = new OfferingSnapshot(
                "CS-301-FALL",
                2,
                1,
                1,
                Set.of("CS-101", "CS-201"),
                List.of("L-101"),
                List.of()
        );
        when(enrollmentService.snapshot()).thenReturn(snapshot);

        mockMvc.perform(get("/api/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value("CS-301-FALL"))
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.enrolledCount").value(1))
                .andExpect(jsonPath("$.availableSeats").value(1))
                .andExpect(jsonPath("$.enrolledLearnerIds", contains("L-101")))
                .andExpect(jsonPath("$.waitlistLearnerIds").isEmpty());
    }
}
