package com.enrollment.web;

/**
 * Request payload for enrollment and drop endpoints.
 */
public record LearnerActionRequest(String learnerId) {
}
