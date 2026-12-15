package com.website.vellfire_init.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The amenities box merges the outlet dataset with Google's restroom flag into one list. */
class StationResultAmenitiesTest {

    private static StationResult station(WashroomAvailability washroom, List<String> amenities) {
        StationResult s = new StationResult();
        s.setWashroomAvailability(washroom);
        s.setAmenities(amenities);
        return s;
    }

    @Test
    void googleWashroomShowsEvenWhenDatasetHasNoAmenities() {
        // The reported bug: card showed "Not available" next to "● Available".
        assertEquals(List.of("Washroom"), station(WashroomAvailability.AVAILABLE, null).getDisplayAmenities());
    }

    @Test
    void googleWashroomIsAddedFirstToDatasetAmenities() {
        assertEquals(List.of("Washroom", "Free Air", "ATM"),
                station(WashroomAvailability.AVAILABLE, List.of("Free Air", "ATM")).getDisplayAmenities());
    }

    @Test
    void washroomIsNotDuplicatedWhenDatasetAlreadyListsOne() {
        assertEquals(List.of("Free Air", "Toilet"),
                station(WashroomAvailability.AVAILABLE, List.of("Free Air", "Toilet")).getDisplayAmenities());
    }

    @Test
    void unknownOrUnavailableWashroomAddsNothing() {
        assertTrue(station(WashroomAvailability.UNKNOWN, null).getDisplayAmenities().isEmpty());
        assertTrue(station(WashroomAvailability.UNAVAILABLE, null).getDisplayAmenities().isEmpty());
        assertEquals(List.of("Free Air"),
                station(WashroomAvailability.UNAVAILABLE, List.of("Free Air")).getDisplayAmenities());
    }

    @Test
    void previewAndMoreCountIncludeTheMergedWashroom() {
        StationResult s = station(WashroomAvailability.AVAILABLE, List.of("Drinking Water", "Free Air", "Parking"));
        assertEquals(List.of("Washroom", "Drinking Water"), s.getAmenityPreview());
        assertEquals(2, s.getMoreAmenitiesCount());
        assertEquals(List.of("Free Air", "Parking"), s.getMoreAmenities());
    }

    @Test
    void twoOrFewerAmenitiesHaveNothingMore() {
        StationResult s = station(WashroomAvailability.AVAILABLE, List.of("Free Air"));
        assertEquals(List.of("Washroom", "Free Air"), s.getAmenityPreview());
        assertEquals(0, s.getMoreAmenitiesCount());
        assertTrue(s.getMoreAmenities().isEmpty());
    }
}
