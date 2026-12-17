package com.website.vellfire_init.config;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestTimingFilterTest {

    private final RequestTimingFilter filter = new RequestTimingFilter();

    @Test
    void searchRequestGetsAnIdDuringTheRequestOnly() throws ServletException, IOException {
        AtomicReference<String> seen = new AtomicReference<>();
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                seen.set(MDC.get(RequestTimingFilter.REQUEST_ID));
            }
        });

        filter.doFilter(new MockHttpServletRequest("POST", "/search/route"), new MockHttpServletResponse(), chain);

        assertTrue(seen.get() != null && seen.get().matches("[0-9a-f]{8}"), "id was " + seen.get());
        assertNull(MDC.get(RequestTimingFilter.REQUEST_ID), "id is cleared after the request");
    }

    @Test
    void otherPathsAreNotTimed() throws ServletException, IOException {
        AtomicReference<String> seen = new AtomicReference<>("unset");
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                seen.set(MDC.get(RequestTimingFilter.REQUEST_ID));
            }
        });

        filter.doFilter(new MockHttpServletRequest("GET", "/css/style.css"), new MockHttpServletResponse(), chain);

        assertNull(seen.get());
    }

    @Test
    void exceptionIsRethrownAndIdCleared() {
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                throw new IllegalStateException("boom");
            }
        });

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                filter.doFilter(new MockHttpServletRequest("POST", "/search"), new MockHttpServletResponse(), chain));

        assertEquals("boom", ex.getMessage());
        assertNull(MDC.get(RequestTimingFilter.REQUEST_ID));
    }
}
