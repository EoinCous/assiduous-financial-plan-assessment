package com.financialplanner.common;

import com.financialplanner.workflow.InvalidWorkflowTransitionException;
import com.financialplanner.workflow.WorkflowNotFoundException;
import com.financialplanner.document.DocumentConflictException;
import com.financialplanner.document.DocumentNotFoundException;
import com.financialplanner.document.DocumentValidationException;
import com.financialplanner.document.StorageNotReadyException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemDetailsFactory problemDetailsFactory;

    public GlobalExceptionHandler(ProblemDetailsFactory problemDetailsFactory) {
        this.problemDetailsFactory = problemDetailsFactory;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        ProblemDetail problem = problemDetailsFactory.create(
                request,
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Request validation failed",
                "One or more request fields are invalid.");
        problem.setProperty(
                "errors",
                exception.getBindingResult().getFieldErrors().stream()
                        .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                        .toList());
        return response(HttpStatus.BAD_REQUEST, problem);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> handleMissingParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.BAD_REQUEST,
                "MISSING_PARAMETER",
                "Invalid request",
                "A required request parameter is missing.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ProblemDetail> handleInvalidRequest(
            Exception exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST",
                "Invalid request",
                "The request could not be read or contains an invalid value.");
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Request validation failed",
                "One or more request values are invalid.");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(
            NoResourceFoundException exception,
            HttpServletRequest request) {
        return notFound(request);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoHandler(
            NoHandlerFoundException exception,
            HttpServletRequest request) {
        return notFound(request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(
            AccessDeniedException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "Access denied",
                "You are not permitted to access this resource.");
    }

    @ExceptionHandler(InvalidWorkflowTransitionException.class)
    public ResponseEntity<ProblemDetail> handleInvalidWorkflowTransition(
            InvalidWorkflowTransitionException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.CONFLICT,
                "INVALID_WORKFLOW_TRANSITION",
                "Workflow transition rejected",
                "The workflow cannot make the requested state transition.");
    }

    @ExceptionHandler(WorkflowNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleWorkflowNotFound(
            WorkflowNotFoundException exception,
            HttpServletRequest request) {
        return notFound(request);
    }

    @ExceptionHandler(DocumentNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleDocumentNotFound(
            DocumentNotFoundException exception,
            HttpServletRequest request) {
        return notFound(request);
    }

    @ExceptionHandler(DocumentConflictException.class)
    public ResponseEntity<ProblemDetail> handleDocumentConflict(
            DocumentConflictException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.CONFLICT,
                "DOCUMENT_CONFLICT",
                "Document operation conflict",
                exception.getMessage());
    }

    @ExceptionHandler(DocumentValidationException.class)
    public ResponseEntity<ProblemDetail> handleDocumentValidation(
            DocumentValidationException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.UNPROCESSABLE_ENTITY,
                "DOCUMENT_VALIDATION_FAILED",
                "Document validation failed",
                exception.getMessage());
    }

    @ExceptionHandler(StorageNotReadyException.class)
    public ResponseEntity<ProblemDetail> handleStorageNotReady(
            StorageNotReadyException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.SERVICE_UNAVAILABLE,
                "DOCUMENT_STORAGE_NOT_READY",
                "Document storage is not ready",
                exception.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(
            ResponseStatusException exception,
            HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(exception.getStatusCode().value());
        if (status == HttpStatus.NOT_FOUND) {
            return notFound(request);
        }
        if (status == HttpStatus.FORBIDDEN) {
            return accessDenied(request);
        }
        return problem(
                request,
                status,
                status.is4xxClientError() ? "REQUEST_REJECTED" : "INTERNAL_SERVER_ERROR",
                status.is4xxClientError() ? "Request rejected" : "Request failed",
                status.is4xxClientError()
                        ? "The request could not be completed."
                        : "An unexpected error occurred.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.METHOD_NOT_ALLOWED,
                "METHOD_NOT_ALLOWED",
                "Method not allowed",
                "The HTTP method is not supported for this resource.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException exception,
            HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "UNSUPPORTED_MEDIA_TYPE",
                "Unsupported media type",
                "The request media type is not supported.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(
            Exception exception,
            HttpServletRequest request) {
        logger.atError()
                .setCause(exception)
                .log("Unhandled request exception");
        return problem(
                request,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_SERVER_ERROR",
                "Internal server error",
                "An unexpected error occurred.");
    }

    private ResponseEntity<ProblemDetail> notFound(HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found",
                "The requested resource was not found.");
    }

    private ResponseEntity<ProblemDetail> accessDenied(HttpServletRequest request) {
        return problem(
                request,
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "Access denied",
                "You are not permitted to access this resource.");
    }

    private ResponseEntity<ProblemDetail> problem(
            HttpServletRequest request,
            HttpStatus status,
            String code,
            String title,
            String detail) {
        return response(
                status,
                problemDetailsFactory.create(request, status, code, title, detail));
    }

    private ResponseEntity<ProblemDetail> response(HttpStatus status, ProblemDetail problem) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private record FieldError(String field, String message) {
    }
}
