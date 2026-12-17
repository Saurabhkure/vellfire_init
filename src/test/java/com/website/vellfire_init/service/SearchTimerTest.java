package com.website.vellfire_init.service;

import com.website.vellfire_init.config.RequestTimingFilter;
import com.website.vellfire_init.model.OutletMatchConfidence;
import com.website.vellfire_init.model.SearchResponse;
import com.website.vellfire_init.model.StationResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchTimerTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private static StationResult cngOnlyStation() {
        StationResult s = new StationResult();
        s.setOutletMatchConfidence(OutletMatchConfidence.LIKELY);
        s.setCngOnlyMatch(true);
        return s;
    }

    @Test
    void lineHasRequestIdStagesCountsAndPerCallValues() {
        MDC.put(RequestTimingFilter.REQUEST_ID, "abc12345");
        SearchTimer timer = new SearchTimer("nearby");

        assertEquals("r", timer.time("google", () -> "r"));
        timer.timeEach("ola", () -> true);
        timer.timeEach("ola", () -> true);
        timer.set("routable", 20);
        timer.finish(new SearchResponse(List.of(new StationResult(), cngOnlyStation())));

        String line = timer.format(1234);

        assertTrue(line.startsWith("TIMING search id=abc12345 type=nearby outcome=OK total_ms=1234 google_ms="), line);
        assertTrue(line.matches(".* ola_ms=\\d+ .*"), line);
        assertTrue(line.contains(" routable=20 stations=2 dataset_matched=1 cng_only=1"), line);
        assertTrue(line.matches(".* ola_each_ms=\\d+,\\d+$"), line);
    }

    @Test
    void outcomeFollowsTheResponse() {
        SearchTimer noResults = new SearchTimer("route");
        noResults.finish(new SearchResponse("No petrol pumps found along this route."));
        assertTrue(noResults.format(0).contains(" outcome=NO_RESULTS "));

        SearchResponse partial = new SearchResponse(List.of());
        partial.setPartialFailure(true);
        SearchTimer partialTimer = new SearchTimer("nearby");
        partialTimer.finish(partial);
        assertTrue(partialTimer.format(0).contains(" outcome=PARTIAL "));
    }

    @Test
    void failedStepIsStillTimed() {
        SearchTimer timer = new SearchTimer("route");

        assertThrows(IllegalStateException.class, () -> timer.time("osrm", () -> {
            throw new IllegalStateException("down");
        }));
        timer.failed(new IllegalStateException("down"));

        String line = timer.format(5);
        assertTrue(line.contains(" outcome=EXCEPTION "), line);
        assertTrue(line.matches(".* osrm_ms=\\d+ error=IllegalStateException$"), line);
        assertFalse(line.contains(" id="), "no id outside a request");
    }
}
