package com.enrollment.web;

import com.enrollment.web.ActionResponses.InvalidRequestResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps malformed or unreadable JSON request bodies to the shared 400 response shape.
 */
@RestControllerAdvice(assignableTypes = OfferingController.class)
public class OfferingExceptionHandler {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<InvalidRequestResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new InvalidRequestResponse("INVALID_REQUEST", "Request body is missing or malformed JSON"));
    }
}
