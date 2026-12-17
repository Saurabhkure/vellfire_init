package com.website.vellfire_init.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Normalized station result returned to the frontend.
 * All optional provider fields are preserved as-is; missing values are represented
 * by null (numbers) or UNKNOWN (enums) — never fabricated.
 */
public class StationResult {

    // ---- Card preview limits ----
    static final int AMENITY_PREVIEW_LIMIT   = 2;
    static final int FUEL_TYPE_PREVIEW_LIMIT = 4;

    // ---- Identity ----
    private String placeId;
    private String name;
    private String address;

    // ---- Place coordinates ----
    private double placeLatitude;
    private double placeLongitude;

    // ---- Routing coordinates ----
    private Double routingLatitude;
    private Double routingLongitude;
    private RoutingDestinationSource routingDestinationSource;

    // ---- Ola Matrix results ----
    private Long drivingDistanceMeters;
    private Long estimatedDurationSeconds;
    private String routePolyline;
    private String matrixStatus;

    // ---- Side analysis ----
    private SideEstimate sideEstimate = SideEstimate.UNKNOWN;
    private String sideMethod;
    private String sideReason;

    // ---- Station details ----
    private WashroomAvailability washroomAvailability = WashroomAvailability.UNKNOWN;
    private List<String> amenities;
    private List<String> fuelTypes;
    private List<String> fuelBrands;
    private Boolean coco;
    private Double googleRating;
    private Integer googleRatingCount;
    private String openStatus;

    // ---- Fuel outlet dataset match ----
    private OutletMatchConfidence outletMatchConfidence;
    private Long outletMatchDistanceMeters;
    private StationBrand datasetBrand;
    private boolean cngOnlyMatch;

    // ---- Maps hand-off ----
    private String mapsUrl;

    // ---- Ranking ----
    private int rank;

    // Getters and setters

    public String getPlaceId() { return placeId; }
    public void setPlaceId(String placeId) { this.placeId = placeId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public double getPlaceLatitude() { return placeLatitude; }
    public void setPlaceLatitude(double placeLatitude) { this.placeLatitude = placeLatitude; }

    public double getPlaceLongitude() { return placeLongitude; }
    public void setPlaceLongitude(double placeLongitude) { this.placeLongitude = placeLongitude; }

    public Double getRoutingLatitude() { return routingLatitude; }
    public void setRoutingLatitude(Double routingLatitude) { this.routingLatitude = routingLatitude; }

    public Double getRoutingLongitude() { return routingLongitude; }
    public void setRoutingLongitude(Double routingLongitude) { this.routingLongitude = routingLongitude; }

    public RoutingDestinationSource getRoutingDestinationSource() { return routingDestinationSource; }
    public void setRoutingDestinationSource(RoutingDestinationSource routingDestinationSource) { this.routingDestinationSource = routingDestinationSource; }

    public Long getDrivingDistanceMeters() { return drivingDistanceMeters; }
    public void setDrivingDistanceMeters(Long drivingDistanceMeters) { this.drivingDistanceMeters = drivingDistanceMeters; }

    public Long getEstimatedDurationSeconds() { return estimatedDurationSeconds; }
    public void setEstimatedDurationSeconds(Long estimatedDurationSeconds) { this.estimatedDurationSeconds = estimatedDurationSeconds; }

    public String getRoutePolyline() { return routePolyline; }
    public void setRoutePolyline(String routePolyline) { this.routePolyline = routePolyline; }

    public String getMatrixStatus() { return matrixStatus; }
    public void setMatrixStatus(String matrixStatus) { this.matrixStatus = matrixStatus; }

    public SideEstimate getSideEstimate() { return sideEstimate; }
    public void setSideEstimate(SideEstimate sideEstimate) { this.sideEstimate = sideEstimate; }

    public String getSideMethod() { return sideMethod; }
    public void setSideMethod(String sideMethod) { this.sideMethod = sideMethod; }

    public String getSideReason() { return sideReason; }
    public void setSideReason(String sideReason) { this.sideReason = sideReason; }

    public WashroomAvailability getWashroomAvailability() { return washroomAvailability; }
    public void setWashroomAvailability(WashroomAvailability washroomAvailability) { this.washroomAvailability = washroomAvailability; }

    public List<String> getAmenities() { return amenities; }
    public void setAmenities(List<String> amenities) { this.amenities = amenities; }

    public List<String> getFuelTypes() { return fuelTypes; }
    public void setFuelTypes(List<String> fuelTypes) { this.fuelTypes = fuelTypes; }

    public List<String> getFuelBrands() { return fuelBrands; }
    public void setFuelBrands(List<String> fuelBrands) { this.fuelBrands = fuelBrands; }

    public Boolean getCoco() { return coco; }
    public void setCoco(Boolean coco) { this.coco = coco; }

    public Double getGoogleRating() { return googleRating; }
    public void setGoogleRating(Double googleRating) { this.googleRating = googleRating; }

    public Integer getGoogleRatingCount() { return googleRatingCount; }
    public void setGoogleRatingCount(Integer googleRatingCount) { this.googleRatingCount = googleRatingCount; }

    public String getOpenStatus() { return openStatus; }
    public void setOpenStatus(String openStatus) { this.openStatus = openStatus; }

    public OutletMatchConfidence getOutletMatchConfidence() { return outletMatchConfidence; }
    public void setOutletMatchConfidence(OutletMatchConfidence outletMatchConfidence) { this.outletMatchConfidence = outletMatchConfidence; }

    public Long getOutletMatchDistanceMeters() { return outletMatchDistanceMeters; }
    public void setOutletMatchDistanceMeters(Long outletMatchDistanceMeters) { this.outletMatchDistanceMeters = outletMatchDistanceMeters; }

    public StationBrand getDatasetBrand() { return datasetBrand; }
    public void setDatasetBrand(StationBrand datasetBrand) { this.datasetBrand = datasetBrand; }

    /** True when the only dataset match is a CNG-only record: CNG is known, other fuels are not. */
    public boolean isCngOnlyMatch() { return cngOnlyMatch; }
    public void setCngOnlyMatch(boolean cngOnlyMatch) { this.cngOnlyMatch = cngOnlyMatch; }

    public String getMapsUrl() { return mapsUrl; }
    public void setMapsUrl(String mapsUrl) { this.mapsUrl = mapsUrl; }

    public int getRank() { return rank; }
    public void setRank(int rank) { this.rank = rank; }

    // Convenience helpers used in the template

    public String getFormattedDistance() {
        if (drivingDistanceMeters == null) return "Not available";
        if (drivingDistanceMeters >= 1000) {
            return String.format("%.1f km", drivingDistanceMeters / 1000.0);
        }
        return drivingDistanceMeters + " m";
    }

    public String getFormattedDuration() {
        if (estimatedDurationSeconds == null) return "Not available";
        long mins = estimatedDurationSeconds / 60;
        if (mins < 1) return "< 1 min";
        if (mins < 60) return mins + " min";
        return (mins / 60) + " hr " + (mins % 60) + " min";
    }

    public String getSideDisplayLabel() {
        return sideEstimate != null ? sideEstimate.toDisplayLabel() : SideEstimate.UNKNOWN.toDisplayLabel();
    }

    public String getWashroomDisplayLabel() {
        return washroomAvailability != null ? washroomAvailability.toDisplayLabel() : WashroomAvailability.UNKNOWN.toDisplayLabel();
    }

    /** Brand from the station name; falls back to the matched dataset outlet's brand when the name has none. */
    public StationBrand getBrand() {
        StationBrand fromName = StationBrand.fromName(name);
        return fromName == StationBrand.UNKNOWN && datasetBrand != null ? datasetBrand : fromName;
    }

    public boolean isOutletMatched() {
        return outletMatchConfidence != null;
    }

    /**
     * Amenities from approved sources, or an empty list when none are known (never sample values).
     * Combines the fuel outlet dataset's amenities with Google's restroom flag: when Google reports
     * a washroom and the dataset doesn't already list one, "Washroom" is added first.
     */
    public List<String> getDisplayAmenities() {
        List<String> merged = amenities != null ? new ArrayList<>(amenities) : new ArrayList<>();
        if (washroomAvailability == WashroomAvailability.AVAILABLE
                && merged.stream().noneMatch(StationResult::isWashroomAmenity)) {
            merged.add(0, WASHROOM_AMENITY);
        }
        return Collections.unmodifiableList(merged);
    }

    static final String WASHROOM_AMENITY = "Washroom";

    private static boolean isWashroomAmenity(String amenity) {
        if (amenity == null) return false;
        String a = amenity.toLowerCase(Locale.ROOT);
        return a.contains("washroom") || a.contains("toilet") || a.contains("restroom");
    }

    /** First few amenities for the card; the rest are summarised by {@link #getMoreAmenitiesCount()}. */
    public List<String> getAmenityPreview() {
        List<String> all = getDisplayAmenities();
        return all.subList(0, Math.min(all.size(), AMENITY_PREVIEW_LIMIT));
    }

    public int getMoreAmenitiesCount() {
        return Math.max(0, getDisplayAmenities().size() - AMENITY_PREVIEW_LIMIT);
    }

    /** Amenities after the preview — shown when the user taps "+N more" on the card. */
    public List<String> getMoreAmenities() {
        List<String> all = getDisplayAmenities();
        return all.subList(Math.min(all.size(), AMENITY_PREVIEW_LIMIT), all.size());
    }

    /** Fuel types from an approved source, or an empty list when none are known (never sample values). */
    public List<String> getDisplayFuelTypes() {
        return fuelTypes != null ? fuelTypes : List.of();
    }

    /** First few fuel types for the chip row; the rest are summarised by {@link #getMoreFuelTypesCount()}. */
    public List<String> getFuelTypePreview() {
        List<String> all = getDisplayFuelTypes();
        return all.subList(0, Math.min(all.size(), FUEL_TYPE_PREVIEW_LIMIT));
    }

    public int getMoreFuelTypesCount() {
        return Math.max(0, getDisplayFuelTypes().size() - FUEL_TYPE_PREVIEW_LIMIT);
    }

    public boolean isRoutingSuccessful() {
        return "OK".equalsIgnoreCase(matrixStatus) && drivingDistanceMeters != null;
    }
}
