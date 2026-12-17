package com.website.vellfire_init.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Measures the full server time of each search request — services plus page rendering — and
 * writes one INFO line when it ends:
 * <pre>
 * TIMING request id=3f9a1c2e method=POST path=/search status=200 total_ms=2140
 * </pre>
 * The short request id is put in the MDC so every log line of the request carries it
 * (see {@code logging.pattern.level}), and the matching {@code TIMING search} line repeats it.
 * Only the path is logged: no query string, form fields or coordinates.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTimingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID = "requestId";

    private static final Logger log = LoggerFactory.getLogger(RequestTimingFilter.class);

    /** Only search requests are timed; static assets and the landing page are skipped. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/search");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        MDC.put(REQUEST_ID, requestId);
        long start = System.nanoTime();
        String outcome = "";
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException ex) {
            outcome = " error=" + ex.getClass().getSimpleName();
            throw ex;
        } finally {
            long totalMs = (System.nanoTime() - start) / 1_000_000;
            log.info("TIMING request id={} method={} path={} status={} total_ms={}{}",
                    requestId, request.getMethod(), request.getRequestURI(), response.getStatus(), totalMs, outcome);
            MDC.remove(REQUEST_ID);
        }
    }
}
