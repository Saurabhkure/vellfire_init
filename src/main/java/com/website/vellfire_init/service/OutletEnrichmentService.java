package com.website.vellfire_init.service;

import com.website.vellfire_init.model.StationBrand;
import com.website.vellfire_init.model.StationResult;
import com.website.vellfire_init.model.WashroomAvailability;
import com.website.vellfire_init.outlet.FuelOutlet;
import com.website.vellfire_init.outlet.FuelOutletMatcher;
import com.website.vellfire_init.outlet.OutletMatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Adds fuel types, amenities and brand from the India Fuel Outlets dataset to stations
 * found through Google Places. Stations without a match are left untouched, so the UI
 * shows those fields as not available — values are never guessed.
 */
@Service
public class OutletEnrichmentService {

    private static final Logger log = LoggerFactory.getLogger(OutletEnrichmentService.class);

    static final String TOILET_TOKEN = "toilet";

    // Display labels, in the order shown on the card.
    private static final Map<String, String> FUEL_LABELS = orderedLabels(
            "petrol", "Petrol",
            "premium_petrol", "Premium Petrol",
            "diesel", "Diesel",
            "premium_diesel", "Premium Diesel",
            "e20", "E20",
            "cng", "CNG",
            "lpg", "LPG",
            "ev_charging", "EV Charging",
            "battery_swap", "Battery Swap");

    private static final Map<String, String> AMENITY_LABELS = orderedLabels(
            TOILET_TOKEN, "Washroom",
            "drinking_water", "Drinking Water",
            "free_air", "Free Air",
            "nitrogen_air", "Nitrogen Air",
            "parking", "Parking",
            "convenience_store", "Convenience Store",
            "cafe", "Cafe",
            "restaurant", "Restaurant",
            "atm", "ATM",
            "puc", "PUC",
            "vehicle_repair", "Vehicle Repair",
            "puncture_repair", "Puncture Repair",
            "tyre_service", "Tyre Service",
            "vehicle_wash", "Vehicle Wash",
            "oil_change", "Oil Change",
            "battery_service", "Battery Service",
            "lubricants", "Lubricants",
            "insurance", "Insurance",
            "windscreen_cleaning", "Windscreen Cleaning",
            "dormitory", "Dormitory");

    private final FuelOutletMatcher matcher;

    public OutletEnrichmentService(FuelOutletMatcher matcher) {
        this.matcher = matcher;
    }

    public void enrich(List<StationResult> stations) {
        if (stations == null || stations.isEmpty() || !matcher.isAvailable()) return;

        int matched = 0;
        for (StationResult station : stations) {
            StationBrand brandFromName = StationBrand.fromName(station.getName());
            Optional<OutletMatch> match = matcher.findMatch(
                    station.getPlaceLatitude(), station.getPlaceLongitude(), brandFromName);
            if (match.isEmpty()) {
                log.debug("No dataset outlet for place {} (brand {})", station.getPlaceId(), brandFromName);
                continue;
            }
            apply(station, match.get());
            matched++;
            log.debug("Matched place {} to {} outlet {} — {} at {} m", station.getPlaceId(),
                    match.get().outlet().source(), match.get().outlet().sourceId(),
                    match.get().confidence(), station.getOutletMatchDistanceMeters());
        }
        log.debug("Dataset enrichment: {} of {} stations matched", matched, stations.size());
    }

    private void apply(StationResult station, OutletMatch match) {
        FuelOutlet outlet = match.outlet();
        station.setOutletMatchConfidence(match.confidence());
        station.setOutletMatchDistanceMeters(Math.round(match.distanceMeters()));
        station.setDatasetBrand(StationBrand.fromDatasetSource(outlet.source()));
        station.setFuelTypes(fuelLabels(outlet.fuels()));
        station.setAmenities(amenityLabels(outlet.amenities()));
        station.setFuelBrands(outlet.fuelBrands());
        station.setCoco(outlet.coco());
        station.setCngOnlyMatch(outlet.isCngOnly());

        // Google's explicit restroom value always wins. A dataset "toilet" only fills in an
        // unknown value; its absence never turns into UNAVAILABLE.
        if (station.getWashroomAvailability() == null || station.getWashroomAvailability() == WashroomAvailability.UNKNOWN) {
            if (outlet.amenities().contains(TOILET_TOKEN)) {
                station.setWashroomAvailability(WashroomAvailability.AVAILABLE);
            }
        }
    }

    /** Maps tokens to labels in display order; unknown tokens are appended with a readable fallback label. */
    private static List<String> toLabels(List<String> tokens, Map<String, String> labels) {
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            if (tokens.contains(entry.getKey())) result.add(entry.getValue());
        }
        for (String token : tokens) {
            if (!labels.containsKey(token)) {
                String fallback = fallbackLabel(token);
                if (!fallback.isEmpty() && !result.contains(fallback)) result.add(fallback);
            }
        }
        return List.copyOf(result);
    }

    static List<String> fuelLabels(List<String> tokens) { return toLabels(tokens, FUEL_LABELS); }

    static List<String> amenityLabels(List<String> tokens) { return toLabels(tokens, AMENITY_LABELS); }

    private static String fallbackLabel(String token) {
        StringBuilder sb = new StringBuilder();
        for (String word : token.trim().split("[_\\s]+")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    private static Map<String, String> orderedLabels(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
