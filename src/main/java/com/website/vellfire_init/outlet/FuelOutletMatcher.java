package com.website.vellfire_init.outlet;

import com.website.vellfire_init.model.OutletMatchConfidence;
import com.website.vellfire_init.model.StationBrand;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Matches a Google place to the nearest dataset outlet. Google and the dataset share no ID,
 * so the match is by coordinates, constrained by brand:
 * <ul>
 *   <li>Brand known from the Google name and covered by the dataset: nearest outlet of the
 *       same brand within {@code app.outlets.match-radius-brand-meters} → CONFIRMED.</li>
 *   <li>Brand unknown: nearest outlet of any brand within the tighter
 *       {@code app.outlets.match-radius-unbranded-meters} → LIKELY.</li>
 *   <li>Brand known but not in the dataset (Shell, Nayara): never matched to a retail outlet.</li>
 * </ul>
 * Retail outlets always win. Only when none matches is the nearest CNG-only record within
 * {@code app.outlets.match-radius-cng-meters} used, for any brand → LIKELY. This keeps a CNG-only
 * record from replacing a pump's full fuel and amenity data.
 */
@Service
public class FuelOutletMatcher {

    private final FuelOutletIndex index;
    private final double brandRadiusMeters;
    private final double unbrandedRadiusMeters;
    private final double cngRadiusMeters;

    public FuelOutletMatcher(FuelOutletIndex index,
                             @Value("${app.outlets.match-radius-brand-meters:75}") double brandRadiusMeters,
                             @Value("${app.outlets.match-radius-unbranded-meters:50}") double unbrandedRadiusMeters,
                             @Value("${app.outlets.match-radius-cng-meters:50}") double cngRadiusMeters) {
        this.index = index;
        this.brandRadiusMeters = brandRadiusMeters;
        this.unbrandedRadiusMeters = unbrandedRadiusMeters;
        this.cngRadiusMeters = cngRadiusMeters;
    }

    public Optional<OutletMatch> findMatch(double lat, double lng, StationBrand brand) {
        List<FuelOutlet> nearby = index.nearby(lat, lng);
        Optional<OutletMatch> retail = findRetailOutlet(nearby, lat, lng, brand);
        return retail.isPresent() ? retail : findCngOnly(nearby, lat, lng);
    }

    private Optional<OutletMatch> findRetailOutlet(List<FuelOutlet> nearby, double lat, double lng, StationBrand brand) {
        StationBrand detected = brand != null ? brand : StationBrand.UNKNOWN;
        boolean unbranded = detected == StationBrand.UNKNOWN;
        String requiredSource = detected.getDatasetSource();
        if (!unbranded && requiredSource == null) {
            return Optional.empty();
        }
        double maxDistance = unbranded ? unbrandedRadiusMeters : brandRadiusMeters;

        FuelOutlet best = null;
        double bestDistance = Double.MAX_VALUE;
        for (FuelOutlet outlet : nearby) {
            if (outlet.isCngOnly()) continue;
            if (!unbranded && !requiredSource.equalsIgnoreCase(outlet.source())) continue;
            double d = GeoDistance.haversineMeters(lat, lng, outlet.latitude(), outlet.longitude());
            if (d <= maxDistance && d < bestDistance) {
                best = outlet;
                bestDistance = d;
            }
        }
        if (best == null) return Optional.empty();
        OutletMatchConfidence confidence = unbranded ? OutletMatchConfidence.LIKELY : OutletMatchConfidence.CONFIRMED;
        return Optional.of(new OutletMatch(best, bestDistance, confidence));
    }

    private Optional<OutletMatch> findCngOnly(List<FuelOutlet> nearby, double lat, double lng) {
        FuelOutlet best = null;
        double bestDistance = Double.MAX_VALUE;
        for (FuelOutlet outlet : nearby) {
            if (!outlet.isCngOnly()) continue;
            double d = GeoDistance.haversineMeters(lat, lng, outlet.latitude(), outlet.longitude());
            if (d <= cngRadiusMeters && d < bestDistance) {
                best = outlet;
                bestDistance = d;
            }
        }
        return best == null ? Optional.empty()
                : Optional.of(new OutletMatch(best, bestDistance, OutletMatchConfidence.LIKELY));
    }

    public boolean isAvailable() {
        return !index.isEmpty();
    }
}
