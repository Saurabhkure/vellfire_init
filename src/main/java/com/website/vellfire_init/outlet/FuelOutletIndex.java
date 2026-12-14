package com.website.vellfire_init.outlet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable in-memory spatial index of fuel outlets.
 *
 * Outlets are bucketed into fixed 0.01° cells (~1.1 km). {@link #nearby} returns the outlets
 * in a point's cell and its 8 neighbours, which always covers at least ~1 km around the point —
 * far more than the match radii — so a lookup scans a handful of outlets instead of all of them.
 * Safe for concurrent reads.
 */
public final class FuelOutletIndex {

    static final double CELL_DEGREES = 0.01;

    private static final FuelOutletIndex EMPTY = new FuelOutletIndex(Map.of(), 0);

    private final Map<Long, List<FuelOutlet>> cells;
    private final int size;

    private FuelOutletIndex(Map<Long, List<FuelOutlet>> cells, int size) {
        this.cells = cells;
        this.size = size;
    }

    public static FuelOutletIndex empty() {
        return EMPTY;
    }

    public static FuelOutletIndex of(Collection<FuelOutlet> outlets) {
        Map<Long, List<FuelOutlet>> buckets = new HashMap<>();
        for (FuelOutlet outlet : outlets) {
            long key = cellKey(cellIndex(outlet.latitude()), cellIndex(outlet.longitude()));
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(outlet);
        }
        buckets.replaceAll((key, list) -> List.copyOf(list));
        return new FuelOutletIndex(Collections.unmodifiableMap(buckets), outlets.size());
    }

    /** Outlets in the cell containing the point and the 8 surrounding cells. */
    public List<FuelOutlet> nearby(double lat, double lng) {
        if (cells.isEmpty() || !GeoDistance.isValidCoordinate(lat, lng)) return List.of();
        int latIdx = cellIndex(lat);
        int lngIdx = cellIndex(lng);
        List<FuelOutlet> result = new ArrayList<>();
        for (int dLat = -1; dLat <= 1; dLat++) {
            for (int dLng = -1; dLng <= 1; dLng++) {
                List<FuelOutlet> bucket = cells.get(cellKey(latIdx + dLat, lngIdx + dLng));
                if (bucket != null) result.addAll(bucket);
            }
        }
        return result;
    }

    public int size() { return size; }

    public int cellCount() { return cells.size(); }

    public boolean isEmpty() { return size == 0; }

    private static int cellIndex(double degrees) {
        return (int) Math.floor(degrees / CELL_DEGREES);
    }

    // |lngIdx| <= 18_000, so multiplying latIdx by 100_000 keeps every key unique.
    private static long cellKey(int latIdx, int lngIdx) {
        return latIdx * 100_000L + lngIdx;
    }
}
