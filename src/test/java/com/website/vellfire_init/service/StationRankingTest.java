package com.website.vellfire_init.service;

import com.website.vellfire_init.model.StationResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StationRankingTest {

    private static StationResult routed(String id, long meters) {
        StationResult s = new StationResult();
        s.setPlaceId(id);
        s.setDrivingDistanceMeters(meters);
        s.setMatrixStatus("OK");
        return s;
    }

    private static StationResult unrouted(String id) {
        StationResult s = new StationResult();
        s.setPlaceId(id);
        return s;
    }

    private static String ids(List<StationResult> stations) {
        return stations.stream().map(StationResult::getPlaceId).collect(Collectors.joining(","));
    }

    @Test
    void sortsNearestToFarthest() {
        List<StationResult> ranked = StationRanking.nearestFirst(List.of(
                routed("far", 66_000), routed("near", 1_600), routed("mid", 3_800)));
        assertEquals("near,mid,far", ids(ranked));
    }

    @Test
    void stationsWithoutDistanceGoLastInTheirOriginalOrder() {
        List<StationResult> ranked = StationRanking.nearestFirst(List.of(
                unrouted("x1"), routed("b", 2_000), unrouted("x2"), routed("a", 1_000)));
        assertEquals("a,b,x1,x2", ids(ranked));
    }

    @Test
    void setsRankOneToNInSortedOrder() {
        List<StationResult> ranked = StationRanking.nearestFirst(List.of(
                routed("c", 300), routed("a", 100), routed("b", 200)));
        assertEquals(List.of(1, 2, 3), ranked.stream().map(StationResult::getRank).toList());
        assertEquals("a", ranked.get(0).getPlaceId());
    }

    @Test
    void failedRoutingCountsAsNoDistanceEvenIfAValueIsPresent() {
        StationResult failed = routed("failed", 10);
        failed.setMatrixStatus("FAILED");
        assertEquals("ok,failed", ids(StationRanking.nearestFirst(List.of(failed, routed("ok", 5_000)))));
    }
}
