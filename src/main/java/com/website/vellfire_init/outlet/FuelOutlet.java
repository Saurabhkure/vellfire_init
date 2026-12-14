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

    public FuelOutlet {
        fuels = fuels == null ? List.of() : List.copyOf(fuels);
        fuelBrands = fuelBrands == null ? List.of() : List.copyOf(fuelBrands);
        amenities = amenities == null ? List.of() : List.copyOf(amenities);
    }
}
