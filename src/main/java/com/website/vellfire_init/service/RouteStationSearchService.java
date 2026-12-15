package com.website.vellfire_init.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.website.vellfire_init.model.SearchResponse;
import com.website.vellfire_init.model.StationResult;
import com.website.vellfire_init.model.WashroomAvailability;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds petrol pumps along a driving route.
 *
 * Step 1 — OSRM: fetch the driving route between source and destination,
 *           extract the precision-5 encoded polyline.
 * Step 2 — Google Places searchText: search for gas stations along that polyline
 *           using searchAlongRouteParameters.
 * Step 3 — Add fuel types, amenities and brand from the fuel outlet dataset.
 */
@Service
public class RouteStationSearchService {

    private static final Logger log = LoggerFactory.getLogger(RouteStationSearchService.class);

    private static final String OSRM_BASE   = "https://router.project-osrm.org/route/v1/driving";
    private static final String PLACES_URL  = "https://places.googleapis.com/v1/places:searchText";
    private static final String FIELD_MASK  =
            "places.id,places.displayName,places.formattedAddress,places.location," +
            "places.businessStatus,places.currentOpeningHours,places.regularOpeningHours," +
            "places.rating,places.userRatingCount,places.restroom,routingSummaries";

    private final RestClient restClient;
    private final OutletEnrichmentService outletEnrichmentService;

    @Value("${app.google.places.api-key}")
    private String apiKey;

    public RouteStationSearchService(RestClient restClient,
                                     OutletEnrichmentService outletEnrichmentService) {
        this.restClient = restClient;
        this.outletEnrichmentService = outletEnrichmentService;
    }

    public SearchResponse search(double sourceLat, double sourceLng,
                                 double destLat,   double destLng) {

        // ── Step 1: OSRM route ──────────────────────────────────────────────
        String osrmUrl = String.format(
                "%s/%f,%f;%f,%f?overview=full&geometries=polyline&steps=false",
                OSRM_BASE, sourceLng, sourceLat, destLng, destLat);

        log.debug("OSRM request: {}", osrmUrl);

        OsrmResponse osrm;
        try {
            osrm = restClient.get()
                    .uri(osrmUrl)
                    .retrieve()
                    .body(OsrmResponse.class);
        } catch (Exception ex) {
            log.error("OSRM call failed: {}", ex.getMessage(), ex);
            return new SearchResponse("Could not fetch route from OSRM. Please try again.");
        }

        if (osrm == null || !"Ok".equals(osrm.code) ||
                osrm.routes == null || osrm.routes.isEmpty()) {
            log.warn("OSRM returned no route: {}", osrm != null ? osrm.code : "null");
            return new SearchResponse("No route found between the selected locations.");
        }

        String polyline = osrm.routes.get(0).geometry;
        double distanceKm = osrm.routes.get(0).distance / 1000.0;
        long   durationSec = (long) osrm.routes.get(0).duration;

        log.debug("OSRM polyline length={} distance={}km duration={}s",
                polyline.length(), String.format("%.1f", distanceKm), durationSec);

        // ── Step 2: Google Places searchText along route ────────────────────
        Map<String, Object> body = new HashMap<>();
        body.put("textQuery", "petrol pump OR gas station OR fuel station");
        body.put("pageSize", 20);
        body.put("includedType", "gas_station");
        body.put("searchAlongRouteParameters", Map.of(
                "polyline", Map.of("encodedPolyline", polyline)
        ));
        body.put("routingParameters", Map.of(
                "origin", Map.of("latitude", sourceLat, "longitude", sourceLng)
        ));

        log.debug("Places searchText request body prepared");

        PlacesTextSearchResponse placesResponse;
        try {
            placesResponse = restClient.post()
                    .uri(PLACES_URL)
                    .header("X-Goog-Api-Key", apiKey)
                    .header("X-Goog-FieldMask", FIELD_MASK)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(PlacesTextSearchResponse.class);
        } catch (Exception ex) {
            log.error("Google Places searchText failed: {}", ex.getMessage(), ex);
            return new SearchResponse("Could not search for stations along the route. Please try again.");
        }

        if (placesResponse == null || placesResponse.places == null || placesResponse.places.isEmpty()) {
            return new SearchResponse("No petrol pumps found along this route.");
        }

        log.debug("Places returned {} results", placesResponse.places.size());

        // ── Map results to StationResult ────────────────────────────────────
        List<StationResult> stations = new ArrayList<>();
        List<RoutingSummary> summaries = placesResponse.routingSummaries != null
                ? placesResponse.routingSummaries : List.of();

        for (int i = 0; i < placesResponse.places.size(); i++) {
            PlaceDto p = placesResponse.places.get(i);
            if (p.id == null || p.location == null) continue;
            if (!"OPERATIONAL".equalsIgnoreCase(p.businessStatus)) continue;

            StationResult s = new StationResult();
            s.setPlaceId(p.id);
            s.setName(p.displayName != null ? p.displayName.text : "Unknown Station");
            s.setAddress(p.formattedAddress);
            s.setPlaceLatitude(p.location.latitude);
            s.setPlaceLongitude(p.location.longitude);
            s.setGoogleRating(p.rating);
            s.setGoogleRatingCount(p.userRatingCount);
            s.setMapsUrl(GoogleMapsLinks.placeUrl(p.id, p.location.latitude, p.location.longitude));

            // Open status
            OpeningHours hours = p.currentOpeningHours != null
                    ? p.currentOpeningHours : p.regularOpeningHours;
            if (hours != null && hours.openNow != null) {
                s.setOpenStatus(Boolean.TRUE.equals(hours.openNow) ? "Open" : "Closed");
            }

            // Washroom
            if (Boolean.TRUE.equals(p.restroom)) {
                s.setWashroomAvailability(WashroomAvailability.AVAILABLE);
            } else if (Boolean.FALSE.equals(p.restroom)) {
                s.setWashroomAvailability(WashroomAvailability.UNAVAILABLE);
            } else {
                s.setWashroomAvailability(WashroomAvailability.UNKNOWN);
            }

            // Routing summary (detour distance/duration from Google)
            if (i < summaries.size()) {
                RoutingSummary summary = summaries.get(i);
                if (summary.legs != null && !summary.legs.isEmpty()) {
                    RoutingLeg leg = summary.legs.get(0);
                    if (leg.distanceMeters != null) {
                        s.setDrivingDistanceMeters(leg.distanceMeters.longValue());
                    }
                    if (leg.duration != null) {
                        // duration comes as "123s"
                        String durStr = leg.duration.replace("s", "").trim();
                        try {
                            s.setEstimatedDurationSeconds(Long.parseLong(durStr));
                        } catch (NumberFormatException ignored) {}
                    }
                    s.setMatrixStatus("OK");
                }
            }

            s.setRank(stations.size() + 1);
            stations.add(s);
        }

        if (stations.isEmpty()) {
            return new SearchResponse("No operational petrol pumps found along this route.");
        }

        log.debug("Mapped {} stations for route results", stations.size());

        // ── Step 3: Fuel outlet dataset enrichment ──────────────────────────
        outletEnrichmentService.enrich(stations);

        SearchResponse resp = new SearchResponse(stations);
        resp.setRoutePolyline(polyline);
        return resp;
    }

    // ── Inner DTOs for OSRM ─────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class OsrmResponse {
        @JsonProperty("code")    String code;
        @JsonProperty("routes")  List<OsrmRoute> routes;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class OsrmRoute {
        @JsonProperty("geometry") String geometry;
        @JsonProperty("distance") double distance;
        @JsonProperty("duration") double duration;
    }

    // ── Inner DTOs for Google Places searchText ──────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class PlacesTextSearchResponse {
        @JsonProperty("places")            List<PlaceDto> places;
        @JsonProperty("routingSummaries")  List<RoutingSummary> routingSummaries;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class PlaceDto {
        @JsonProperty("id")                     String id;
        @JsonProperty("displayName")            DisplayName displayName;
        @JsonProperty("formattedAddress")       String formattedAddress;
        @JsonProperty("location")               LatLng location;
        @JsonProperty("businessStatus")         String businessStatus;
        @JsonProperty("rating")                 Double rating;
        @JsonProperty("userRatingCount")        Integer userRatingCount;
        @JsonProperty("currentOpeningHours")    OpeningHours currentOpeningHours;
        @JsonProperty("regularOpeningHours")    OpeningHours regularOpeningHours;
        @JsonProperty("restroom")               Boolean restroom;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class DisplayName {
        @JsonProperty("text") String text;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class LatLng {
        @JsonProperty("latitude")  double latitude;
        @JsonProperty("longitude") double longitude;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class OpeningHours {
        @JsonProperty("openNow") Boolean openNow;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class RoutingSummary {
        @JsonProperty("legs") List<RoutingLeg> legs;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class RoutingLeg {
        @JsonProperty("distanceMeters") Double distanceMeters;
        @JsonProperty("duration")       String duration;
    }
}
