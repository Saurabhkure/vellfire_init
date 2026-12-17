package com.website.vellfire_init.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.website.vellfire_init.dto.google.GooglePlacesResponse;
import com.website.vellfire_init.dto.google.GooglePlacesResponse.PlaceDto;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds petrol pumps along a driving route.
 *
 * Step 1 — OSRM: fetch the driving route between source and destination,
 *           extract the precision-5 encoded polyline.
 * Step 2 — Google Places searchText: search for gas stations along that polyline
 *           using searchAlongRouteParameters.
 * Step 3 — Add fuel types, amenities and brand from the fuel outlet dataset.
 *
 * Places returned by Google are also persisted to Supabase asynchronously (insert-only).
 */
@Service
public class RouteStationSearchService {

    private static final Logger log = LoggerFactory.getLogger(RouteStationSearchService.class);

    private static final String OSRM_BASE   = "https://router.project-osrm.org/route/v1/driving";
    private static final String PLACES_URL  = "https://places.googleapis.com/v1/places:searchText";
    // nextPageToken must be in the field mask, otherwise Google never returns it.
    private static final String FIELD_MASK  =
            "places.id,places.displayName,places.formattedAddress,places.location," +
            "places.businessStatus,places.currentOpeningHours,places.regularOpeningHours," +
            "places.rating,places.userRatingCount,places.restroom,routingSummaries,nextPageToken";

    /** Text Search returns at most 20 results per page and serves at most 3 pages (60 results). */
    static final int GOOGLE_PAGE_SIZE = 20;
    static final int GOOGLE_MAX_PAGES = 3;

    private final RestClient restClient;
    private final OutletEnrichmentService outletEnrichmentService;
    private final GooglePlacesStorageService googlePlacesStorageService;

    @Value("${app.google.places.api-key}")
    private String apiKey;

    /** Pages to request per route search (1–3). Each page is a separately billed Places request. */
    @Value("${app.search.route-max-pages:3}")
    private int routeMaxPages;

    public RouteStationSearchService(RestClient restClient,
                                     OutletEnrichmentService outletEnrichmentService,
                                     GooglePlacesStorageService googlePlacesStorageService) {
        this.restClient = restClient;
        this.outletEnrichmentService = outletEnrichmentService;
        this.googlePlacesStorageService = googlePlacesStorageService;
    }

    public SearchResponse search(double sourceLat, double sourceLng,
                                 double destLat,   double destLng) {
        SearchTimer timer = new SearchTimer("route");
        try {
            return timer.finish(search(sourceLat, sourceLng, destLat, destLng, timer));
        } catch (RuntimeException ex) {
            timer.failed(ex);
            throw ex;
        } finally {
            timer.log();
        }
    }

    private SearchResponse search(double sourceLat, double sourceLng,
                                  double destLat,   double destLng, SearchTimer timer) {

        // ── Step 1: OSRM route ──────────────────────────────────────────────
        String osrmUrl = String.format(
                "%s/%f,%f;%f,%f?overview=full&geometries=polyline&steps=false",
                OSRM_BASE, sourceLng, sourceLat, destLng, destLat);

        log.debug("OSRM request: {}", osrmUrl);

        OsrmResponse osrm;
        try {
            osrm = timer.time("osrm", () -> restClient.get()
                    .uri(osrmUrl)
                    .retrieve()
                    .body(OsrmResponse.class));
        } catch (Exception ex) {
            timer.set("osrm_failed", true);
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
        timer.set("route_km", Math.round(distanceKm));

        log.debug("OSRM polyline length={} distance={}km duration={}s",
                polyline.length(), String.format("%.1f", distanceKm), durationSec);

        // ── Step 2: Google Places searchText along route ────────────────────
        Map<String, Object> body = new HashMap<>();
        body.put("textQuery", "petrol pump OR gas station OR fuel station");
        body.put("pageSize", GOOGLE_PAGE_SIZE);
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
            placesResponse = fetchAllPages(body, timer);
        } catch (Exception ex) {
            timer.set("google_failed", true);
            log.error("Google Places searchText failed: {}", ex.getMessage(), ex);
            return new SearchResponse("Could not search for stations along the route. Please try again.");
        }

        timer.set("google_results", placesResponse.places.size());
        if (placesResponse.places.isEmpty()) {
            return new SearchResponse("No petrol pumps found along this route.");
        }

        log.debug("Places returned {} results", placesResponse.places.size());

        // Async fire-and-forget: persist new places to DB (insert-only, skip existing)
        googlePlacesStorageService.saveNewPlacesAsync(placesResponse.places);

        // ── Map results to StationResult ────────────────────────────────────
        List<StationResult> stations = new ArrayList<>();
        List<RoutingSummary> summaries = placesResponse.routingSummaries != null
                ? placesResponse.routingSummaries : List.of();

        for (int i = 0; i < placesResponse.places.size(); i++) {
            PlaceDto p = placesResponse.places.get(i);
            if (p.getId() == null || p.getLocation() == null) continue;
            if (!"OPERATIONAL".equalsIgnoreCase(p.getBusinessStatus())) continue;

            StationResult s = new StationResult();
            s.setPlaceId(p.getId());
            s.setName(p.getDisplayName() != null ? p.getDisplayName().getText() : "Unknown Station");
            s.setAddress(p.getFormattedAddress());
            s.setPlaceLatitude(p.getLocation().getLatitude());
            s.setPlaceLongitude(p.getLocation().getLongitude());
            s.setGoogleRating(p.getRating());
            s.setGoogleRatingCount(p.getUserRatingCount());
            s.setMapsUrl(GoogleMapsLinks.placeUrl(p.getId(),
                    p.getLocation().getLatitude(), p.getLocation().getLongitude()));

            // Open status
            GooglePlacesResponse.OpeningHours hours = p.getCurrentOpeningHours() != null
                    ? p.getCurrentOpeningHours() : p.getRegularOpeningHours();
            if (hours != null && hours.getOpenNow() != null) {
                s.setOpenStatus(Boolean.TRUE.equals(hours.getOpenNow()) ? "Open" : "Closed");
            }

            // Washroom
            if (Boolean.TRUE.equals(p.getRestroom())) {
                s.setWashroomAvailability(WashroomAvailability.AVAILABLE);
            } else if (Boolean.FALSE.equals(p.getRestroom())) {
                s.setWashroomAvailability(WashroomAvailability.UNAVAILABLE);
            } else {
                s.setWashroomAvailability(WashroomAvailability.UNKNOWN);
            }

            // Routing summary (detour distance/duration from Google)
            if (i < summaries.size()) {
                RoutingSummary summary = summaries.get(i);
                if (summary != null && summary.legs != null && !summary.legs.isEmpty()) {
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

            stations.add(s);
        }

        if (stations.isEmpty()) {
            return new SearchResponse("No operational petrol pumps found along this route.");
        }

        log.debug("Mapped {} stations for route results", stations.size());

        // ── Step 3: Fuel outlet dataset enrichment ──────────────────────────
        timer.run("enrich", () -> outletEnrichmentService.enrich(stations));

        // ── Step 4: Nearest first (Google returns route results in its own relevance order) ──
        SearchResponse resp = new SearchResponse(StationRanking.nearestFirst(stations));
        resp.setRoutePolyline(polyline);
        return resp;
    }

    /**
     * Requests up to {@link #routeMaxPages} pages of Text Search results and merges them.
     * Each page's routingSummaries are aligned index-for-index with that page's places, so
     * missing summaries are padded with null to keep the merged lists aligned.
     * The first page's failure propagates (no results at all); a later page's failure is
     * logged and the pages fetched so far are returned.
     */
    PlacesTextSearchResponse fetchAllPages(Map<String, Object> baseBody) {
        return fetchAllPages(baseBody, new SearchTimer("route"));
    }

    /** As {@link #fetchAllPages(Map)}, recording each page's duration in {@code timer} ({@code google_each_ms}). */
    PlacesTextSearchResponse fetchAllPages(Map<String, Object> baseBody, SearchTimer timer) {
        int maxPages = Math.max(1, Math.min(GOOGLE_MAX_PAGES, routeMaxPages));
        PlacesTextSearchResponse merged = new PlacesTextSearchResponse();
        merged.places = new ArrayList<>();
        merged.routingSummaries = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        String pageToken = null;
        for (int page = 1; page <= maxPages; page++) {
            // Google requires every other parameter to be identical on follow-up page requests.
            Map<String, Object> body = new HashMap<>(baseBody);
            if (pageToken != null) body.put("pageToken", pageToken);

            PlacesTextSearchResponse resp;
            try {
                resp = timer.timeEach("google", () -> restClient.post()
                        .uri(PLACES_URL)
                        .header("X-Goog-Api-Key", apiKey)
                        .header("X-Goog-FieldMask", FIELD_MASK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(PlacesTextSearchResponse.class));
            } catch (Exception ex) {
                if (page == 1) throw ex;
                log.warn("Places searchText page {} failed — keeping {} results from earlier pages: {}",
                        page, merged.places.size(), ex.getMessage());
                break;
            }
            if (resp == null || resp.places == null) break;

            List<RoutingSummary> pageSummaries = resp.routingSummaries != null ? resp.routingSummaries : List.of();
            for (int i = 0; i < resp.places.size(); i++) {
                PlaceDto place = resp.places.get(i);
                if (place.getId() != null && !seenIds.add(place.getId())) continue;   // duplicate across pages
                merged.places.add(place);
                merged.routingSummaries.add(i < pageSummaries.size() ? pageSummaries.get(i) : null);
            }
            log.debug("Places searchText page {} returned {} results ({} total)",
                    page, resp.places.size(), merged.places.size());

            pageToken = resp.nextPageToken;
            if (pageToken == null || pageToken.isBlank()) break;
        }
        return merged;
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
        @JsonProperty("nextPageToken")     String nextPageToken;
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
