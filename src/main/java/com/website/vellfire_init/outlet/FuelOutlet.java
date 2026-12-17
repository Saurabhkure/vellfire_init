package com.website.vellfire_init.outlet;

import java.util.List;

/**
 * One outlet from the India Fuel Outlets dataset, reduced to the fields the app uses.
 * Fuel and amenity values are the dataset's normalised tokens (e.g. {@code ev_charging}, {@code toilet}).
 */
public record FuelOutlet(
        String sourceId,
        double latitude,
        double longitude,
        String source,
        String brand,
        Boolean coco,
        List<String> fuels,
        List<String> fuelBrands,
        List<String> amenities) {

    /**
     * {@code source} of records added by {@code tools/fuel-outlets/merge-cng.mjs} for CNG stations
     * that are not near any retail outlet. They carry only the {@code cng} fuel token.
     */
    public static final String CNG_ONLY_SOURCE = "cng";

    public FuelOutlet {
        fuels = fuels == null ? List.of() : List.copyOf(fuels);
        fuelBrands = fuelBrands == null ? List.of() : List.copyOf(fuelBrands);
        amenities = amenities == null ? List.of() : List.copyOf(amenities);
    }

    /** True for a CNG-only record: we know the station sells CNG, nothing else about it. */
    public boolean isCngOnly() {
        return CNG_ONLY_SOURCE.equalsIgnoreCase(source);
    }
}
