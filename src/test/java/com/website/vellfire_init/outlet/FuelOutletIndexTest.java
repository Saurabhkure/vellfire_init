package com.website.vellfire_init.outlet;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelOutletIndexTest {

    static FuelOutlet outlet(String id, String source, double lat, double lng) {
        return new FuelOutlet(id, lat, lng, source, null, null, List.of(), List.of(), List.of());
    }

    @Test
    void nearbyIncludesOutletsInNeighbouringCells() {
        // 18.5000 and 18.4999 fall in different 0.01° cells but are ~11 m apart.
        FuelOutletIndex index = FuelOutletIndex.of(List.of(
                outlet("same-cell", "iocl", 18.5004, 73.9004),
                outlet("cell-below", "hpcl", 18.4999, 73.9001),
                outlet("cell-left", "bpcl", 18.5001, 73.8999)));

        List<String> ids = index.nearby(18.5000, 73.9000).stream().map(FuelOutlet::sourceId).toList();

        assertEquals(3, ids.size());
        assertTrue(ids.containsAll(List.of("same-cell", "cell-below", "cell-left")));
    }

    @Test
    void nearbyExcludesOutletsTwoCellsAway() {
        FuelOutletIndex index = FuelOutletIndex.of(List.of(outlet("far", "iocl", 18.5250, 73.9000)));

        assertTrue(index.nearby(18.5000, 73.9000).isEmpty());
    }

    @Test
    void worksWithNegativeCoordinates() {
        FuelOutletIndex index = FuelOutletIndex.of(List.of(outlet("south-west", "iocl", -33.8601, -70.6001)));

        assertEquals(1, index.nearby(-33.8600, -70.6000).size());
    }

    @Test
    void emptyIndexAndInvalidInputReturnNothing() {
        assertTrue(FuelOutletIndex.empty().isEmpty());
        assertTrue(FuelOutletIndex.empty().nearby(18.5, 73.9).isEmpty());

        FuelOutletIndex index = FuelOutletIndex.of(List.of(outlet("a", "iocl", 18.5, 73.9)));
        assertEquals(1, index.size());
        assertTrue(index.nearby(Double.NaN, 73.9).isEmpty());
        assertTrue(index.nearby(95.0, 73.9).isEmpty());
    }
}
