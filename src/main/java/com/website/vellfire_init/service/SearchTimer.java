package com.website.vellfire_init.service;

import com.website.vellfire_init.config.RequestTimingFilter;
import com.website.vellfire_init.model.SearchResponse;
import com.website.vellfire_init.model.StationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Times the stages of one search and writes a single INFO line when it ends:
 * <pre>
 * TIMING search id=3f9a1c2e type=nearby outcome=OK total_ms=1890 google_ms=812 enrich_ms=4 ola_ms=690 ...
 * </pre>
 * Values are plain {@code key=value} pairs so the lines are easy to grep and compare.
 * Only durations, counts and outcomes are logged — never coordinates, place IDs or names.
 * Not thread-safe: one instance per search, used on the request thread.
 */
final class SearchTimer {

    private static final Logger log = LoggerFactory.getLogger(SearchTimer.class);

    private final String type;
    private final long startNanos = System.nanoTime();
    private final Map<String, Object> fields = new LinkedHashMap<>();
    private final Map<String, List<Long>> series = new LinkedHashMap<>();
    private String outcome = "OK";

    SearchTimer(String type) {
        this.type = type;
    }

    /** Runs {@code step}, adds its duration to {@code <name>_ms} and returns its result. */
    <T> T time(String name, Supplier<T> step) {
        long start = System.nanoTime();
        try {
            return step.get();
        } finally {
            add(name, elapsedMs(start));
        }
    }

    /** {@link #time(String, Supplier)} for steps without a result. */
    void run(String name, Runnable step) {
        time(name, () -> {
            step.run();
            return null;
        });
    }

    /**
     * Like {@link #time(String, Supplier)}, but also records each call separately in
     * {@code <name>_each_ms}, e.g. one value per Ola batch or Places page.
     */
    <T> T timeEach(String name, Supplier<T> step) {
        long start = System.nanoTime();
        try {
            return step.get();
        } finally {
            long ms = elapsedMs(start);
            add(name, ms);
            series.computeIfAbsent(name, k -> new ArrayList<>()).add(ms);
        }
    }

    /** Sets a count or flag, e.g. {@code stations=20}. */
    void set(String key, Object value) {
        fields.put(key, value);
    }

    /** Takes the outcome from the response: OK, PARTIAL (some Ola batches failed) or NO_RESULTS. */
    SearchResponse finish(SearchResponse response) {
        if (response == null || response.hasError()) {
            outcome = "NO_RESULTS";
        } else if (response.isPartialFailure()) {
            outcome = "PARTIAL";
        }
        List<StationResult> stations = response != null && response.getStations() != null
                ? response.getStations() : List.of();
        set("stations", stations.size());
        set("dataset_matched", stations.stream().filter(StationResult::isOutletMatched).count());
        set("cng_only", stations.stream().filter(StationResult::isCngOnlyMatch).count());
        return response;
    }

    /** Marks the search as failed with an unexpected exception; the line is still logged. */
    void failed(RuntimeException ex) {
        outcome = "EXCEPTION";
        set("error", ex.getClass().getSimpleName());
    }

    /** Writes the TIMING line. Call exactly once, from a finally block. */
    void log() {
        log.info(format(elapsedMs(startNanos)));
    }

    String format(long totalMs) {
        StringBuilder sb = new StringBuilder("TIMING search");
        String requestId = MDC.get(RequestTimingFilter.REQUEST_ID);
        if (requestId != null) sb.append(" id=").append(requestId);
        sb.append(" type=").append(type)
          .append(" outcome=").append(outcome)
          .append(" total_ms=").append(totalMs);
        fields.forEach((key, value) -> sb.append(' ').append(key).append('=').append(value));
        series.forEach((key, values) -> sb.append(' ').append(key).append("_each_ms=")
                .append(values.stream().map(String::valueOf).collect(Collectors.joining(","))));
        return sb.toString();
    }

    private void add(String name, long ms) {
        String key = name + "_ms";
        fields.merge(key, ms, (a, b) -> (Long) a + (Long) b);
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
