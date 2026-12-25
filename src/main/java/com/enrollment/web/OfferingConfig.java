package com.enrollment.web;

import com.enrollment.domain.CourseOfferingConfig;
import com.enrollment.domain.Learner;
import com.enrollment.repository.InMemoryLearnerRepository;
import com.enrollment.repository.LearnerRepository;
import com.enrollment.service.OfferingEnrollmentService;
import com.enrollment.service.PrerequisiteEvaluator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Set;

/**
 * Spring wiring for the runnable HTTP runtime.
 * Pre-seeds 10 sample learners (7 eligible, 3 ineligible) for offering CS-301-FALL (capacity 2)
 * as documented in DESIGN.md §2.
 */
@Configuration
public class OfferingConfig {

    @Bean
    public CourseOfferingConfig courseOfferingConfig() {
        return new CourseOfferingConfig(
                "CS-301-FALL",
                2,
                Set.of("CS-101", "CS-201")
        );
    }

    @Bean
    public LearnerRepository learnerRepository() {
        return new InMemoryLearnerRepository(List.of(
                new Learner("L-101", Set.of("CS-101", "CS-201")),
                new Learner("L-102", Set.of("CS-101", "CS-201", "CS-205")),
                new Learner("L-103", Set.of("CS-101", "CS-201")),
                new Learner("L-104", Set.of("CS-101", "CS-201", "MATH-201")),
                new Learner("L-105", Set.of("CS-101", "CS-201")),
                new Learner("L-106", Set.of("CS-101", "CS-201")),
                new Learner("L-107", Set.of("CS-101", "CS-201", "CS-202")),
                new Learner("L-108", Set.of("CS-101")),
                new Learner("L-109", Set.of("CS-201")),
                new Learner("L-110", Set.of())
        ));
    }

    @Bean
    public PrerequisiteEvaluator prerequisiteEvaluator() {
        return new PrerequisiteEvaluator();
    }

    @Bean
    public OfferingEnrollmentService offeringEnrollmentService(
            CourseOfferingConfig courseOfferingConfig,
            LearnerRepository learnerRepository,
            PrerequisiteEvaluator prerequisiteEvaluator
    ) {
        return new OfferingEnrollmentService(courseOfferingConfig, learnerRepository, prerequisiteEvaluator);
    }
}
