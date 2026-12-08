package com.financialplanner.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

@Component
public class ProblemDetailsFactory {

    public ProblemDetail create(
            HttpServletRequest request,
            HttpStatus status,
            String code,
            String title,
            String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("correlationId", correlationId(request));
        return problem;
    }

    public String correlationId(HttpServletRequest request) {
        Object correlationId = request.getAttribute(RequestCorrelationIdFilter.ATTRIBUTE_NAME);
        return correlationId == null ? "unavailable" : correlationId.toString();
    }
}
