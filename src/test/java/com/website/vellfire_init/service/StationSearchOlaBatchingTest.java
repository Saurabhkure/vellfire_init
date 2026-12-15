package com.website.vellfire_init.service;

import com.website.vellfire_init.dto.google.GooglePlacesResponse;
import com.website.vellfire_init.dto.ola.OlaMatrixResponse;
import com.website.vellfire_init.model.SearchResponse;
import com.website.vellfire_init.model.StationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Nearby search sends stations to Ola in batches; one failed batch must not wipe the others. */
class StationSearchOlaBatchingTest {

    private GooglePlacesClient googlePlacesClient;
    private OlaMapsClient olaMapsClient;
    private StationSearchService service;
    private final List<Integer> batchSizes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        googlePlacesClient = mock(GooglePlacesClient.class);
        olaMapsClient = mock(OlaMapsClient.class);
        service = new StationSearchService(googlePlacesClient, olaMapsClient, mock(SideAnalysisService.class),
                mock(GooglePlacesStorageService.class), mock(OutletEnrichmentService.class));
        ReflectionTestUtils.setField(service, "matrixBatchSize", 10);

        GooglePlacesResponse response = new GooglePlacesResponse();
        response.setPlaces(IntStream.range(0, 20).mapToObj(StationSearchOlaBatchingTest::place).collect(Collectors.toList()));
        when(googlePlacesClient.searchNearby(anyDouble(), anyDouble())).thenReturn(response);
    }

    private static GooglePlacesResponse.PlaceDto place(int i) {
        GooglePlacesResponse.PlaceDto p = new GooglePlacesResponse.PlaceDto();
        p.setId("p" + i);
        GooglePlacesResponse.DisplayName name = new GooglePlacesResponse.DisplayName();
        name.setText("Station " + i);
        p.setDisplayName(name);
        GooglePlacesResponse.LatLng loc = new GooglePlacesResponse.LatLng();
        loc.setLatitude(18.5 + i * 0.001);
        loc.setLongitude(73.8);
        p.setLocation(loc);
        p.setBusinessStatus("OPERATIONAL");
        return p;
    }

    /** OK element per destination; distance encodes the station's position in its batch. */
    private static OlaMatrixResponse okMatrix(List<StationResult> batch) {
        List<OlaMatrixResponse.Element> elements = new ArrayList<>();
        for (int i = 0; i < batch.size(); i++) {
            OlaMatrixResponse.Element e = new OlaMatrixResponse.Element();
            e.setStatus("OK");
            e.setDistance(1000L + Long.parseLong(batch.get(i).getPlaceId().substring(1)));
            e.setDuration(120L);
            elements.add(e);
        }
        OlaMatrixResponse.Row row = new OlaMatrixResponse.Row();
        row.setElements(elements);
        OlaMatrixResponse resp = new OlaMatrixResponse();
        resp.setRows(List.of(row));
        return resp;
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendsStationsInBatchesAndMapsResultsToTheRightStations() {
        when(olaMapsClient.getDistanceMatrix(anyDouble(), anyDouble(), anyList())).thenAnswer(inv -> {
            List<StationResult> batch = inv.getArgument(2);
            batchSizes.add(batch.size());
            return okMatrix(batch);
        });

        SearchResponse result = service.search(18.5, 73.8);

        assertEquals(List.of(10, 10), batchSizes);
        assertEquals(20, result.getStations().size());
        assertFalse(result.isPartialFailure());
        // Each station got its own distance back, not a neighbour's.
        for (StationResult s : result.getStations()) {
            assertEquals(1000L + Long.parseLong(s.getPlaceId().substring(1)), s.getDrivingDistanceMeters());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void oneFailedBatchOnlyAffectsItsOwnStations() {
        when(olaMapsClient.getDistanceMatrix(anyDouble(), anyDouble(), anyList())).thenAnswer(inv -> {
            List<StationResult> batch = inv.getArgument(2);
            return batch.get(0).getPlaceId().equals("p0") ? okMatrix(batch) : null;   // second batch fails
        });

        SearchResponse result = service.search(18.5, 73.8);

        assertTrue(result.isPartialFailure());
        long routed = result.getStations().stream().filter(StationResult::isRoutingSuccessful).count();
        assertEquals(10, routed);
    }
}
