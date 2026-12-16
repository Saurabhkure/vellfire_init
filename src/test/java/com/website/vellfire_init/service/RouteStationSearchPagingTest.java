package com.website.vellfire_init.service;

import com.website.vellfire_init.dto.google.GooglePlacesResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

/** Text Search pagination for route searches — uses a mock HTTP server, no real Google calls. */
class RouteStationSearchPagingTest {

    private static final String PLACES_URL = "https://places.googleapis.com/v1/places:searchText";
    private static final Map<String, Object> BODY = Map.of("textQuery", "petrol pump", "pageSize", 20);

    private MockRestServiceServer server;
    private RouteStationSearchService service;
    private GooglePlacesStorageService storageService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        storageService = mock(GooglePlacesStorageService.class);
        service = new RouteStationSearchService(builder.build(), mock(OutletEnrichmentService.class),
                storageService);
        ReflectionTestUtils.setField(service, "apiKey", "test-key");
        ReflectionTestUtils.setField(service, "routeMaxPages", 3);
    }

    /** A page of {@code count} places with ids prefix0..prefixN, one routing summary each. */
    private static String page(String prefix, int count, String nextPageToken) {
        String places = IntStream.range(0, count)
                .mapToObj(i -> "{\"id\":\"" + prefix + i + "\",\"businessStatus\":\"OPERATIONAL\","
                        + "\"location\":{\"latitude\":18.5,\"longitude\":73.8}}")
                .collect(Collectors.joining(","));
        String summaries = IntStream.range(0, count)
                .mapToObj(i -> "{\"legs\":[{\"distanceMeters\":" + (1000 + i) + ",\"duration\":\"60s\"}]}")
                .collect(Collectors.joining(","));
        return "{\"places\":[" + places + "],\"routingSummaries\":[" + summaries + "]"
                + (nextPageToken != null ? ",\"nextPageToken\":\"" + nextPageToken + "\"" : "") + "}";
    }

    private void expectPage(String responseJson) {
        server.expect(requestTo(PLACES_URL)).andExpect(method(HttpMethod.POST))
              .andExpect(header("X-Goog-FieldMask", containsString("nextPageToken")))
              .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));
    }

    @Test
    void mergesUpToThreePagesForSixtyResults() {
        expectPage(page("a", 20, "tok1"));
        server.expect(requestTo(PLACES_URL)).andExpect(content().string(containsString("\"pageToken\":\"tok1\"")))
              .andRespond(withSuccess(page("b", 20, "tok2"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(PLACES_URL)).andExpect(content().string(containsString("\"pageToken\":\"tok2\"")))
              .andRespond(withSuccess(page("c", 20, "tok3"), MediaType.APPLICATION_JSON));

        RouteStationSearchService.PlacesTextSearchResponse merged = service.fetchAllPages(BODY);

        assertEquals(60, merged.places.size());
        assertEquals(60, merged.routingSummaries.size());
        assertEquals("c19", merged.places.get(59).getId());
        server.verify();   // exactly 3 requests even though a 4th token was returned
    }

    @Test
    void firstRequestHasNoPageToken() {
        server.expect(requestTo(PLACES_URL)).andExpect(content().string(not(containsString("pageToken"))))
              .andRespond(withSuccess(page("a", 5, null), MediaType.APPLICATION_JSON));
        service.fetchAllPages(BODY);
        server.verify();
    }

    @Test
    void stopsWhenGoogleReturnsNoNextPageToken() {
        expectPage(page("a", 20, "tok1"));
        expectPage(page("b", 7, null));

        assertEquals(27, service.fetchAllPages(BODY).places.size());
        server.verify();
    }

    @Test
    void respectsConfiguredPageLimit() {
        ReflectionTestUtils.setField(service, "routeMaxPages", 1);
        expectPage(page("a", 20, "tok1"));

        assertEquals(20, service.fetchAllPages(BODY).places.size());
        server.verify();
    }

    @Test
    void laterPageFailureKeepsEarlierResults() {
        expectPage(page("a", 20, "tok1"));
        server.expect(requestTo(PLACES_URL)).andRespond(withServerError());

        assertEquals(20, service.fetchAllPages(BODY).places.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void routeSearchPersistsAllGooglePlaces() {
        server.expect(requestTo(startsWith("https://router.project-osrm.org/")))
              .andRespond(withSuccess("{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"abc\",\"distance\":1000,\"duration\":60}]}",
                      MediaType.APPLICATION_JSON));
        expectPage(page("a", 3, null));

        service.search(18.5, 73.8, 18.6, 73.9);

        ArgumentCaptor<List<GooglePlacesResponse.PlaceDto>> saved = ArgumentCaptor.forClass(List.class);
        verify(storageService).saveNewPlacesAsync(saved.capture());
        assertEquals(List.of("a0", "a1", "a2"),
                saved.getValue().stream().map(GooglePlacesResponse.PlaceDto::getId).toList());
        server.verify();
    }

    @Test
    void firstPageFailurePropagates() {
        server.expect(requestTo(PLACES_URL)).andRespond(withServerError());
        assertThrows(Exception.class, () -> service.fetchAllPages(BODY));
    }

    @Test
    void dropsDuplicatesAcrossPagesAndKeepsSummariesAligned() {
        expectPage(page("a", 3, "tok1"));
        // Page 2 repeats a1 and has one fewer summary than places.
        expectPage("{\"places\":[{\"id\":\"a1\"},{\"id\":\"b0\"},{\"id\":\"b1\"}],"
                + "\"routingSummaries\":[{\"legs\":[{\"distanceMeters\":5}]},{\"legs\":[{\"distanceMeters\":7}]}]}");

        RouteStationSearchService.PlacesTextSearchResponse merged = service.fetchAllPages(BODY);

        assertEquals(5, merged.places.size());                       // a0 a1 a2 b0 b1
        assertEquals(merged.places.size(), merged.routingSummaries.size());
        assertEquals("b0", merged.places.get(3).getId());
        assertEquals(7.0, merged.routingSummaries.get(3).legs.get(0).distanceMeters); // b0 keeps its own summary
        assertNull(merged.routingSummaries.get(4));                   // b1 had no summary
    }
}
