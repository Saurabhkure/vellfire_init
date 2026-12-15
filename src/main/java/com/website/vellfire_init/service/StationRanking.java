package com.website.vellfire_init.service;

import com.website.vellfire_init.model.StationResult;

import java.util.Comparator;
import java.util.List;

/**
 * Default result order for every search: nearest driving distance first.
 * Stations without a usable driving distance go to the end, keeping their original order.
 */
public final class StationRanking {

    private static final Comparator<StationResult> NEAREST_FIRST = Comparator
            .comparing(StationResult::isRoutingSuccessful, Comparator.reverseOrder())
            .thenComparing(s -> s.getDrivingDistanceMeters() != null ? s.getDrivingDistanceMeters() : Long.MAX_VALUE);

    private StationRanking() {}

    /** Returns the stations sorted nearest-first, with {@code rank} set to 1..n in that order. */
    public static List<StationResult> nearestFirst(List<StationResult> stations) {
        List<StationResult> ranked = stations.stream().sorted(NEAREST_FIRST).toList();   // stable sort
        for (int i = 0; i < ranked.size(); i++) {
            ranked.get(i).setRank(i + 1);
        }
        return ranked;
    }
}
