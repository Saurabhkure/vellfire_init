package com.website.vellfire_init.service;

import com.website.vellfire_init.dto.google.GooglePlacesResponse;
import com.website.vellfire_init.dto.ola.OlaMatrixResponse;
import com.website.vellfire_init.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates the full petrol pump discovery flow:
 * Google Places → normalize → dataset enrichment → routing destination selection → Ola Matrix → side analysis → rank
 */
@Service
public class StationSearchService {

    private static final Logger log = LoggerFactory.getLogger(StationSearchService.class);

    private final GooglePlacesClient googlePlacesClient;
    private final OlaMapsClient olaMapsClient;
    private final SideAnalysisService sideAnalysisService;
    private final GooglePlacesStorageService googlePlacesStorageService;
    private final OutletEnrichmentService outletEnrichmentService;

    /** Destinations per Ola Distance Matrix request. */
    @Value("${app.ola.maps.matrix-batch-size:10}")
    private int matrixBatchSize = 10;

    public StationSearchService(GooglePlacesClient googlePlacesClient,
                                OlaMapsClient olaMapsClient,
                                SideAnalysisService sideAnalysisService,
                                GooglePlacesStorageService googlePlacesStorageService,
                                OutletEnrichmentService outletEnrichmentService) {
        this.googlePlacesClient = googlePlacesClient;
        this.olaMapsClient = olaMapsClient;
        this.sideAnalysisService = sideAnalysisService;
        this.googlePlacesStorageService = googlePlacesStorageService;
        this.outletEnrichmentService = outletEnrichmentService;
    }

    public SearchResponse search(double originLat, double originLng) {
        SearchTimer timer = new SearchTimer("nearby");
        try {
            return timer.finish(search(originLat, originLng, timer));
        } catch (RuntimeException ex) {
            timer.failed(ex);
            throw ex;
        } finally {
            timer.log();
        }
    }

    private SearchResponse search(double originLat, double originLng, SearchTimer timer) {

        // Step 1: Google Places nearby search
        GooglePlacesResponse placesResponse = timer.time("google",
                () -> googlePlacesClient.searchNearby(originLat, originLng));
        if (placesResponse == null) {
            timer.set("google_failed", true);
            return new SearchResponse("Unable to reach Google Places. Please try again later.");
        }

        List<GooglePlacesResponse.PlaceDto> places = placesResponse.getPlaces();
        timer.set("google_results", places != null ? places.size() : 0);
        if (places == null || places.isEmpty()) {
            return new SearchResponse("No petrol pumps found in the search area.");
        }

        // Async fire-and-forget: persist new places to DB (insert-only, skip existing)
        googlePlacesStorageService.saveNewPlacesAsync(places);

        // Step 2: Normalize places into internal station model
        List<StationResult> stations = new ArrayList<>();
        for (GooglePlacesResponse.PlaceDto place : places) {
            StationResult station = normalizePlaceDto(place);
            if (station != null) {
                stations.add(station);
            }
        }

        if (stations.isEmpty()) {
            return new SearchResponse("No valid petrol pump records could be processed.");
        }

        // Step 3: Exclude UNKNOWN business status — only keep OPERATIONAL
        stations.removeIf(s -> {
            boolean unknown = !"OPERATIONAL".equalsIgnoreCase(
                    getOriginalBusinessStatus(places, s.getPlaceId()));
            if (unknown) {
                log.debug("Excluding station {} — businessStatus not OPERATIONAL", s.getPlaceId());
            }
            return unknown;
        });

        if (stations.isEmpty()) {
            return new SearchResponse("No operational petrol pumps found in the area.");
        }

        // Step 3b: Fuel types, amenities and brand from the fuel outlet dataset
        timer.run("enrich", () -> outletEnrichmentService.enrich(stations));

        // Step 4: Select routing destination (navigation point or place location fallback)
        List<StationResult> routableStations = new ArrayList<>();
        for (StationResult station : stations) {
            selectRoutingDestination(station, places);
            if (station.getRoutingLatitude() != null) {
                routableStations.add(station);
            } else {
                log.debug("Station {} has no routing destination — excluding from Ola Matrix", station.getPlaceId());
            }
        }

        // Step 5: Ola Maps Distance Matrix — in batches, so one rejected request only
        // affects that batch's stations rather than every result.
        boolean partialFailure = false;
        int failedBatches = 0;
        int batchSize = Math.max(1, matrixBatchSize);
        for (int from = 0; from < routableStations.size(); from += batchSize) {
            List<StationResult> batch = routableStations.subList(from, Math.min(from + batchSize, routableStations.size()));
            if (!timer.timeEach("ola", () -> applyMatrixBatch(originLat, originLng, batch))) {
                partialFailure = true;
                failedBatches++;
            }
        }
        timer.set("routable", routableStations.size());
        timer.set("ola_failed_batches", failedBatches);

        // Step 6: Side analysis for stations with a successful polyline
        timer.run("side", () -> {
            for (StationResult station : routableStations) {
                if (station.isRoutingSuccessful()) {
                    sideAnalysisService.analyse(station);
                }
            }
        });

        // Step 7: Set Maps URL (Google Maps place page using place ID)
        for (StationResult station : stations) {
            station.setMapsUrl(GoogleMapsLinks.placeUrl(
                    station.getPlaceId(), station.getPlaceLatitude(), station.getPlaceLongitude()));
        }

        // Step 8: Rank by driving distance ascending; stations without routing go to the end
        SearchResponse response = new SearchResponse(StationRanking.nearestFirst(stations));
        response.setPartialFailure(partialFailure);
        return response;
    }

    // ---- Private helpers ----

    private StationResult normalizePlaceDto(GooglePlacesResponse.PlaceDto place) {
        if (place.getId() == null || place.getLocation() == null) {
            log.warn("Skipping place with missing id or location");
            return null;
        }

        StationResult station = new StationResult();
        station.setPlaceId(place.getId());

        // Name
        if (place.getDisplayName() != null && place.getDisplayName().getText() != null) {
            station.setName(place.getDisplayName().getText());
        } else {
            station.setName("Unknown Station");
        }

        station.setAddress(place.getFormattedAddress());
        station.setPlaceLatitude(place.getLocation().getLatitude());
        station.setPlaceLongitude(place.getLocation().getLongitude());
        station.setGoogleRating(place.getRating());
        station.setGoogleRatingCount(place.getUserRatingCount());

        // Washroom — only set to AVAILABLE/UNAVAILABLE if explicitly returned
        if (Boolean.TRUE.equals(place.getRestroom())) {
            station.setWashroomAvailability(WashroomAvailability.AVAILABLE);
        } else if (Boolean.FALSE.equals(place.getRestroom())) {
            station.setWashroomAvailability(WashroomAvailability.UNAVAILABLE);
        } else {
            station.setWashroomAvailability(WashroomAvailability.UNKNOWN);
        }

        // Fuel types: API does not return fuel type data in the current field mask — unknown
        station.setFuelTypes(null);

        // Open status from currentOpeningHours (preferred) or regularOpeningHours
        GooglePlacesResponse.OpeningHours hours = place.getCurrentOpeningHours() != null
                ? place.getCurrentOpeningHours()
                : place.getRegularOpeningHours();
        if (hours != null && hours.getOpenNow() != null) {
            station.setOpenStatus(Boolean.TRUE.equals(hours.getOpenNow()) ? "Open" : "Closed");
        } else {
            station.setOpenStatus(null);
        }

        return station;
    }

    private void selectRoutingDestination(StationResult station,
                                          List<GooglePlacesResponse.PlaceDto> places) {
        GooglePlacesResponse.PlaceDto place = findPlace(places, station.getPlaceId());
        if (place == null) return;

        List<GooglePlacesResponse.NavigationPoint> navPoints = place.getNavigationPoints();
        if (navPoints != null) {
            // Prefer a DRIVE nav point that is NOT a PARKING point
            for (GooglePlacesResponse.NavigationPoint np : navPoints) {
                if (isDriveMode(np) && !isParkingUsage(np)) {
                    station.setRoutingLatitude(np.getLocation().getLatitude());
                    station.setRoutingLongitude(np.getLocation().getLongitude());
                    station.setRoutingDestinationSource(RoutingDestinationSource.DRIVE_NAVIGATION_POINT);
                    return;
                }
            }
        }

        // Fallback: use main place location (approved per PRD Section 5, Step 4, item 4)
        station.setRoutingLatitude(station.getPlaceLatitude());
        station.setRoutingLongitude(station.getPlaceLongitude());
        station.setRoutingDestinationSource(RoutingDestinationSource.PLACE_LOCATION_FALLBACK);
    }

    /**
     * Runs one Ola Distance Matrix request for {@code batch} and applies the results.
     * Elements come back in the same order as the batch's destinations.
     *
     * @return true when every station in the batch got an OK element
     */
    private boolean applyMatrixBatch(double originLat, double originLng, List<StationResult> batch) {
        OlaMatrixResponse matrixResponse = olaMapsClient.getDistanceMatrix(originLat, originLng, batch);
        if (matrixResponse == null || matrixResponse.getRows() == null || matrixResponse.getRows().isEmpty()) {
            batch.forEach(s -> s.setMatrixStatus("FAILED"));
            log.warn("Ola Maps Distance Matrix returned no usable response for a batch of {} stations", batch.size());
            return false;
        }

        boolean allOk = true;
        List<OlaMatrixResponse.Element> elements = matrixResponse.getRows().get(0).getElements();
        for (int i = 0; i < batch.size(); i++) {
            StationResult station = batch.get(i);
            if (elements != null && i < elements.size()) {
                OlaMatrixResponse.Element elem = elements.get(i);
                applyMatrixElement(station, elem);
                if (!"OK".equalsIgnoreCase(elem.getStatus())) allOk = false;
            } else {
                station.setMatrixStatus("FAILED");
                allOk = false;
            }
        }
        return allOk;
    }

    private void applyMatrixElement(StationResult station, OlaMatrixResponse.Element elem) {
        station.setMatrixStatus(elem.getStatus());
        if ("OK".equalsIgnoreCase(elem.getStatus())) {
            station.setDrivingDistanceMeters(elem.getDistance());
            station.setEstimatedDurationSeconds(elem.getDuration());
            station.setRoutePolyline(elem.getPolyline());
        }
    }

    private boolean isDriveMode(GooglePlacesResponse.NavigationPoint np) {
        return np.getTravelModes() != null && np.getTravelModes().contains("DRIVE");
    }

    private boolean isParkingUsage(GooglePlacesResponse.NavigationPoint np) {
        return np.getUsages() != null && np.getUsages().contains("PARKING");
    }

    private GooglePlacesResponse.PlaceDto findPlace(List<GooglePlacesResponse.PlaceDto> places, String placeId) {
        if (places == null || placeId == null) return null;
        return places.stream().filter(p -> placeId.equals(p.getId())).findFirst().orElse(null);
    }

    private String getOriginalBusinessStatus(List<GooglePlacesResponse.PlaceDto> places, String placeId) {
        GooglePlacesResponse.PlaceDto place = findPlace(places, placeId);
        return place != null ? place.getBusinessStatus() : null;
    }
}
