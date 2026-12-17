package com.website.vellfire_init.outlet;

import com.website.vellfire_init.model.OutletMatchConfidence;
import com.website.vellfire_init.model.StationBrand;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static com.website.vellfire_init.outlet.FuelOutletIndexTest.outlet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelOutletMatcherTest {

    private static final double LAT = 18.5005;
    private static final double LNG = 73.9005;
    // ~1.11 m per 0.00001° of latitude
    private static final double METER = 1.0 / 111_195.0;

    private static FuelOutletMatcher matcher(FuelOutlet... outlets) {
        return new FuelOutletMatcher(FuelOutletIndex.of(List.of(outlets)), 75, 50, 50);
    }

    private static FuelOutlet northBy(String id, String source, double meters) {
        return outlet(id, source, LAT + meters * METER, LNG);
    }

    @Test
    void sameBrandWithinRadiusIsConfirmed() {
        Optional<OutletMatch> match = matcher(northBy("iocl-40", "iocl", 40))
                .findMatch(LAT, LNG, StationBrand.INDIAN_OIL);

        assertTrue(match.isPresent());
        assertEquals("iocl-40", match.get().outlet().sourceId());
        assertEquals(OutletMatchConfidence.CONFIRMED, match.get().confidence());
        assertEquals(40, match.get().distanceMeters(), 1.0);
    }

    @Test
    void closerOutletOfAnotherBrandIsIgnored() {
        Optional<OutletMatch> match = matcher(northBy("hpcl-10", "hpcl", 10), northBy("iocl-60", "iocl", 60))
                .findMatch(LAT, LNG, StationBrand.INDIAN_OIL);

        assertEquals("iocl-60", match.orElseThrow().outlet().sourceId());
    }

    @Test
    void nearestOfSeveralSameBrandOutletsWins() {
        Optional<OutletMatch> match = matcher(northBy("bpcl-70", "bpcl", 70), northBy("bpcl-20", "bpcl", 20))
                .findMatch(LAT, LNG, StationBrand.BPCL);

        assertEquals("bpcl-20", match.orElseThrow().outlet().sourceId());
    }

    @Test
    void sameBrandBeyondRadiusIsNotMatched() {
        assertTrue(matcher(northBy("iocl-90", "iocl", 90)).findMatch(LAT, LNG, StationBrand.INDIAN_OIL).isEmpty());
    }

    @Test
    void unknownBrandUsesTighterRadiusAndIsLikely() {
        Optional<OutletMatch> close = matcher(northBy("jio-45", "jio", 45)).findMatch(LAT, LNG, StationBrand.UNKNOWN);
        assertEquals(OutletMatchConfidence.LIKELY, close.orElseThrow().confidence());

        assertTrue(matcher(northBy("jio-60", "jio", 60)).findMatch(LAT, LNG, StationBrand.UNKNOWN).isEmpty());
        assertTrue(matcher(northBy("jio-45", "jio", 45)).findMatch(LAT, LNG, null).isPresent(),
                "null brand is treated as unknown");
    }

    @Test
    void brandsNotInDatasetAreNeverMatched() {
        FuelOutletMatcher matcher = matcher(northBy("iocl-0", "iocl", 0));

        assertTrue(matcher.findMatch(LAT, LNG, StationBrand.SHELL).isEmpty());
        assertTrue(matcher.findMatch(LAT, LNG, StationBrand.NAYARA).isEmpty());
    }

    @Test
    void retailOutletWinsOverCloserCngOnlyRecord() {
        FuelOutletMatcher matcher = matcher(northBy("cng-5", "cng", 5), northBy("iocl-30", "iocl", 30));

        assertEquals("iocl-30", matcher.findMatch(LAT, LNG, StationBrand.UNKNOWN).orElseThrow().outlet().sourceId());
        assertEquals("iocl-30", matcher.findMatch(LAT, LNG, StationBrand.INDIAN_OIL).orElseThrow().outlet().sourceId());
    }

    @Test
    void cngOnlyRecordIsUsedWhenNoRetailOutletMatches() {
        FuelOutletMatcher matcher = matcher(northBy("cng-20", "cng", 20), northBy("hpcl-10", "hpcl", 10));

        // No Indian Oil outlet nearby, and Shell isn't in the dataset: both fall back to the CNG record.
        for (StationBrand brand : List.of(StationBrand.INDIAN_OIL, StationBrand.SHELL)) {
            OutletMatch match = matcher.findMatch(LAT, LNG, brand).orElseThrow();
            assertEquals("cng-20", match.outlet().sourceId(), brand.name());
            assertEquals(OutletMatchConfidence.LIKELY, match.confidence());
        }
    }

    @Test
    void cngOnlyRecordBeyondRadiusIsNotMatched() {
        assertTrue(matcher(northBy("cng-60", "cng", 60)).findMatch(LAT, LNG, StationBrand.UNKNOWN).isEmpty());
    }

    @Test
    void emptyIndexIsUnavailable() {
        FuelOutletMatcher matcher = new FuelOutletMatcher(FuelOutletIndex.empty(), 75, 50, 50);

        assertFalse(matcher.isAvailable());
        assertTrue(matcher.findMatch(LAT, LNG, StationBrand.HP).isEmpty());
    }
}
