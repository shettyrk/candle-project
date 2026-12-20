package com.glowandwick.exception;

import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class Errors {
    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail domain(ResponseStatusException ex) {
        return ex.getBody();
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    ProblemDetail missing() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Record unavailable");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "This change conflicts with an existing record or stock limit");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException e) {
        var err = e.getBindingResult().getFieldError();
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                err == null ? "Check the form" : err.getField() + " " + err.getDefaultMessage());
    }
}
