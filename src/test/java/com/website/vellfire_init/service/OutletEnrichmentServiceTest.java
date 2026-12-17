package com.website.vellfire_init.service;

import com.website.vellfire_init.model.OutletMatchConfidence;
import com.website.vellfire_init.model.StationBrand;
import com.website.vellfire_init.model.StationResult;
import com.website.vellfire_init.model.WashroomAvailability;
import com.website.vellfire_init.outlet.FuelOutlet;
import com.website.vellfire_init.outlet.FuelOutletIndex;
import com.website.vellfire_init.outlet.FuelOutletMatcher;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutletEnrichmentServiceTest {

    private static final double LAT = 18.5005;
    private static final double LNG = 73.9005;

    private static final FuelOutlet IOCL_OUTLET = new FuelOutlet("T-1", LAT, LNG, "iocl", "Indian Oil", true,
            List.of("diesel", "cng", "petrol", "ev_charging", "e20"), List.of("xp95"),
            List.of("parking", "free_air", "toilet", "drinking_water", "atm"));

    private static final FuelOutlet HPCL_NO_TOILET = new FuelOutlet("T-2", LAT + 0.02, LNG, "hpcl", "HP", null,
            List.of("petrol"), List.of(), List.of("free_air"));

    private final OutletEnrichmentService service = new OutletEnrichmentService(
            new FuelOutletMatcher(FuelOutletIndex.of(List.of(IOCL_OUTLET, HPCL_NO_TOILET)), 75, 50, 50));

    private static StationResult station(String name, double lat, WashroomAvailability washroom) {
        StationResult s = new StationResult();
        s.setPlaceId("place-" + name.hashCode());
        s.setName(name);
        s.setPlaceLatitude(lat);
        s.setPlaceLongitude(LNG);
        s.setWashroomAvailability(washroom);
        return s;
    }

    @Test
    void matchedStationGetsOrderedLabelsAndMatchDetails() {
        StationResult s = station("Indian Oil - Test Fuels", LAT, WashroomAvailability.UNKNOWN);

        service.enrich(List.of(s));

        assertEquals(List.of("Petrol", "Diesel", "E20", "CNG", "EV Charging"), s.getFuelTypes());
        assertEquals(List.of("Washroom", "Drinking Water", "Free Air", "Parking", "ATM"), s.getAmenities());
        assertEquals(List.of("xp95"), s.getFuelBrands());
        assertEquals(Boolean.TRUE, s.getCoco());
        assertEquals(OutletMatchConfidence.CONFIRMED, s.getOutletMatchConfidence());
        assertEquals(0L, s.getOutletMatchDistanceMeters());
        assertTrue(s.isOutletMatched());
    }

    @Test
    void datasetToiletFillsUnknownWashroomOnly() {
        StationResult unknown = station("Indian Oil A", LAT, WashroomAvailability.UNKNOWN);
        StationResult googleSaysNo = station("Indian Oil B", LAT, WashroomAvailability.UNAVAILABLE);

        service.enrich(List.of(unknown, googleSaysNo));

        assertEquals(WashroomAvailability.AVAILABLE, unknown.getWashroomAvailability());
        assertEquals(WashroomAvailability.UNAVAILABLE, googleSaysNo.getWashroomAvailability(),
                "an explicit Google value always wins");
    }

    @Test
    void missingToiletNeverBecomesUnavailable() {
        StationResult s = station("HP Pitstop", LAT + 0.02, WashroomAvailability.UNKNOWN);

        service.enrich(List.of(s));

        assertTrue(s.isOutletMatched());
        assertEquals(WashroomAvailability.UNKNOWN, s.getWashroomAvailability());
    }

    @Test
    void unbrandedNameTakesBrandFromDataset() {
        StationResult s = station("Singh Fuel Station", LAT, WashroomAvailability.UNKNOWN);

        service.enrich(List.of(s));

        assertEquals(OutletMatchConfidence.LIKELY, s.getOutletMatchConfidence());
        assertEquals(StationBrand.INDIAN_OIL, s.getBrand());
    }

    @Test
    void unmatchedStationIsLeftUntouched() {
        StationResult s = station("Shell Petrol Pump", LAT, WashroomAvailability.UNKNOWN);

        service.enrich(List.of(s));

        assertFalse(s.isOutletMatched());
        assertNull(s.getFuelTypes());
        assertNull(s.getAmenities());
        assertEquals(StationBrand.SHELL, s.getBrand());
        assertTrue(s.getDisplayFuelTypes().isEmpty());
        assertTrue(s.getDisplayAmenities().isEmpty());
        assertEquals(WashroomAvailability.UNKNOWN, s.getWashroomAvailability());
    }

    @Test
    void cngOnlyMatchShowsJustCng() {
        FuelOutlet cngOnly = new FuelOutlet("cng-c1", LAT + 0.05, LNG, FuelOutlet.CNG_ONLY_SOURCE, null, null,
                List.of("cng"), List.of(), List.of());
        OutletEnrichmentService withCng = new OutletEnrichmentService(
                new FuelOutletMatcher(FuelOutletIndex.of(List.of(IOCL_OUTLET, cngOnly)), 75, 50, 50));
        StationResult s = station("Shell Petrol Pump", LAT + 0.05, WashroomAvailability.UNKNOWN);

        withCng.enrich(List.of(s));

        assertEquals(List.of("CNG"), s.getDisplayFuelTypes());
        assertTrue(s.isCngOnlyMatch());
        assertEquals(OutletMatchConfidence.LIKELY, s.getOutletMatchConfidence());
        assertTrue(s.getDisplayAmenities().isEmpty());
        assertEquals(StationBrand.SHELL, s.getBrand());
        assertEquals(WashroomAvailability.UNKNOWN, s.getWashroomAvailability());
    }

    @Test
    void retailMatchIsNotCngOnly() {
        StationResult s = station("Indian Oil - Test Fuels", LAT, WashroomAvailability.UNKNOWN);

        service.enrich(List.of(s));

        assertFalse(s.isCngOnlyMatch());
    }

    @Test
    void unknownTokensGetReadableLabelsAtTheEnd() {
        assertEquals(List.of("Petrol", "Hydrogen Fuel"), OutletEnrichmentService.fuelLabels(List.of("hydrogen_fuel", "petrol")));
        assertEquals(List.of("Washroom", "Air Pump"), OutletEnrichmentService.amenityLabels(List.of("air_pump", "toilet")));
    }

    @Test
    void emptyIndexSkipsEnrichment() {
        OutletEnrichmentService disabled = new OutletEnrichmentService(
                new FuelOutletMatcher(FuelOutletIndex.empty(), 75, 50, 50));
        StationResult s = station("Indian Oil", LAT, WashroomAvailability.UNKNOWN);

        disabled.enrich(List.of(s));

        assertFalse(s.isOutletMatched());
    }
}
