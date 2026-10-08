package com.repocare.backend.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Logs one line per completed request and assigns a requestId. Ordered before Spring Security so 401/403
 * responses are logged with their real status. Never reads headers other than X-Request-Id, or any body.
 *
 * <p>This filter is the only place that logs an unhandled exception's stack trace; Tomcat's own duplicate
 * log for the dispatcher servlet is switched off in application.yml.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String REQUEST_ID_MDC_KEY = "requestId";
    public static final String UID_MDC_KEY = "uid";

    private static final Logger LOGGER = LoggerFactory.getLogger(RequestLoggingFilter.class);
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final String ACTUATOR_PREFIX = "/actuator/";
    private static final int UNHANDLED_EXCEPTION_STATUS = 500;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (request.getRequestURI().startsWith(ACTUATOR_PREFIX)) {
            doFilterLoggingUnhandled(request, response, filterChain);
            return;
        }

        long startNanos = System.nanoTime();
        String requestId = resolveRequestId(request.getHeader(REQUEST_ID_HEADER));
        MDC.put(REQUEST_ID_MDC_KEY, requestId);
        // Set before the chain runs: security entry points may commit the response early.
        response.setHeader(REQUEST_ID_HEADER, requestId);
        boolean unhandled = true;
        try {
            doFilterLoggingUnhandled(request, response, filterChain);
            unhandled = false;
        } finally {
            // An unhandled exception becomes a 500 via the container's error dispatch, unless the response was
            // already committed: then the client keeps the status that was already sent.
            int status = unhandled && !response.isCommitted() ? UNHANDLED_EXCEPTION_STATUS : response.getStatus();
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            LOGGER.info("{} {} -> {} ({} ms)", request.getMethod(), request.getRequestURI(), status, durationMs);
            MDC.clear();
        }
    }

    private void doFilterLoggingUnhandled(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException | Error exception) {
            LOGGER.error("Unhandled exception for {} {}: {}", request.getMethod(), request.getRequestURI(),
                    exception.getClass().getName(), exception);
            throw exception;
        }
    }

    static String resolveRequestId(String incoming) {
        if (incoming != null && VALID_REQUEST_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }
}
