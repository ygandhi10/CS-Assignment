package com.enrollment.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class EnrollmentApplicationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void seededRuntimeOfferingSupportsEnrollWaitlistPrereqRejectionAndFifoPromotion() throws Exception {
        mockMvc.perform(get("/api/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value("CS-301-FALL"))
                .andExpect(jsonPath("$.capacity").value(2))
                .andExpect(jsonPath("$.enrolledCount").value(0))
                .andExpect(jsonPath("$.availableSeats").value(2));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("ENROLLED"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-102\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("ENROLLED"));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("WAITLISTED"))
                .andExpect(jsonPath("$.waitlistPosition").value(1));

        mockMvc.perform(post("/api/offering/enroll")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-108\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.outcome").value("PREREQUISITE_NOT_MET"))
                .andExpect(jsonPath("$.missingPrerequisites", contains("CS-201")));

        mockMvc.perform(post("/api/offering/drop")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("DROPPED_FROM_COURSE"))
                .andExpect(jsonPath("$.promotedLearnerId").value("L-103"));

        mockMvc.perform(get("/api/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolledLearnerIds", contains("L-102", "L-103")))
                .andExpect(jsonPath("$.waitlistLearnerIds").isEmpty());
    }
}
