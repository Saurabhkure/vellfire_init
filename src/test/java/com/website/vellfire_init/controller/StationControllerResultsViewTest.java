package com.website.vellfire_init.controller;

import com.website.vellfire_init.model.SearchResponse;
import com.website.vellfire_init.model.StationResult;
import com.website.vellfire_init.model.WashroomAvailability;
import com.website.vellfire_init.service.GoogleMapsLinks;
import com.website.vellfire_init.service.RouteStationSearchService;
import com.website.vellfire_init.service.StationSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Renders results.html against mocked search results — no external API calls. */
@WebMvcTest(StationController.class)
@TestPropertySource(properties = "app.google.places.api-key=test-key")
class StationControllerResultsViewTest {

    @Autowired private MockMvc mockMvc;
    @MockBean  private StationSearchService stationSearchService;
    @MockBean  private RouteStationSearchService routeStationSearchService;

    private static StationResult station(String name, String openStatus, WashroomAvailability washroom) {
        StationResult s = new StationResult();
        s.setPlaceId("place-" + name.hashCode());
        s.setName(name);
        s.setPlaceLatitude(18.56);
        s.setPlaceLongitude(73.91);
        s.setDrivingDistanceMeters(1400L);
        s.setEstimatedDurationSeconds(300L);
        s.setMatrixStatus("OK");
        s.setGoogleRating(4.2);
        s.setGoogleRatingCount(12);
        s.setOpenStatus(openStatus);
        s.setWashroomAvailability(washroom);
        s.setMapsUrl(GoogleMapsLinks.placeUrl("x", 18.56, 73.91));
        return s;
    }

    @Test
    void nearbyResultsRenderNewCardLayout() throws Exception {
        StationResult enriched = station("IndianOil - Singh Fuel Station", "Closed", WashroomAvailability.AVAILABLE);
        enriched.setFuelTypes(List.of("Petrol", "Diesel", "E20", "CNG", "EV Charging", "LPG"));
        enriched.setAmenities(List.of("Washroom", "Drinking Water", "Free Air", "Parking"));

        when(stationSearchService.search(anyDouble(), anyDouble())).thenReturn(new SearchResponse(List.of(
                enriched,
                station("HP Pitstop", "Open", WashroomAvailability.UNAVAILABLE),
                station("Singh Fuel Station", null, WashroomAvailability.UNKNOWN)
        )));

        mockMvc.perform(post("/search").param("latitude", "18.55").param("longitude", "73.88"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Pumps Nearby")))
                .andExpect(content().string(containsString("3 stations nearby")))
                .andExpect(content().string(containsString("brand-badge--indian-oil")))
                .andExpect(content().string(containsString("Indian Oil Corporation Ltd.")))
                .andExpect(content().string(containsString("brand-badge--hp")))
                .andExpect(content().string(containsString("brand-badge--unknown")))
                .andExpect(content().string(containsString("src=\"/img/brands/indian-oil.png\"")))
                .andExpect(content().string(containsString("src=\"/img/brands/hp.png\"")))
                .andExpect(content().string(containsString("alt=\"Indian Oil Corporation Ltd. logo\"")))
                .andExpect(content().string(containsString(">AMENITIES<")))
                // First 2 amenities visible; the rest rendered hidden behind a real "+2 more" button
                .andExpect(content().string(containsString(">Washroom, Drinking Water</span>")))
                .andExpect(content().string(containsString("class=\"amenity-rest\" hidden>, Free Air, Parking</span>")))
                .andExpect(content().string(containsString("class=\"more-count amenity-toggle\"")))
                .andExpect(content().string(containsString("data-more-label=\"+2 more\"")))
                .andExpect(content().string(containsString(">+2 more</button>")))
                .andExpect(content().string(containsString("CNG")))
                // All six fuel types render in the scrollable row (no "+N" chip); arrows are toggled by JS
                .andExpect(content().string(not(containsString("fuel-chip--more"))))
                .andExpect(content().string(containsString("fuel-scroll-btn--next")))
                .andExpect(content().string(containsString("EV Charging</span>")))
                // EV shows only as a fuel chip, not as a badge in the card header; the EV switch still filters
                .andExpect(content().string(not(containsString("ev-badge"))))
                .andExpect(content().string(containsString("data-ev=\"1\"")))
                .andExpect(content().string(containsString("LPG</span>")))
                .andExpect(content().string(containsString("This pump keeps its secrets")))
                .andExpect(content().string(containsString("Not available")))
                .andExpect(content().string(not(containsString("Washroom, Air"))))
                .andExpect(content().string(containsString("India Fuel Outlets dataset, CC BY 4.0")))
                .andExpect(content().string(containsString("status-closed")))
                .andExpect(content().string(containsString("status-open")))
                .andExpect(content().string(containsString("View Details")))
                .andExpect(content().string(containsString("/feedback?placeId=")))
                .andExpect(content().string(containsString(
                        "href=\"https://www.google.com/maps/search/?api=1&amp;query=18.560000%2C73.910000&amp;query_place_id=x\"")))
                .andExpect(content().string(containsString("has-sheet")));
    }

    @Test
    void routeResultsUseRouteWording() throws Exception {
        SearchResponse response = new SearchResponse(List.of(
                station("Bharat Petroleum - Scammer Petrol Pump", "Open", WashroomAvailability.AVAILABLE)));
        when(routeStationSearchService.search(anyDouble(), anyDouble(), anyDouble(), anyDouble())).thenReturn(response);

        mockMvc.perform(post("/search/route")
                        .param("sourceLat", "18.55").param("sourceLng", "73.88")
                        .param("destLat", "19.07").param("destLng", "72.87"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Pump Along Your Route")))
                .andExpect(content().string(containsString("1 station on your route")))
                .andExpect(content().string(containsString("brand-badge--bpcl")))
                // Google says washroom available, dataset has no amenities: one consistent answer.
                .andExpect(content().string(containsString(">Washroom</span>")))
                .andExpect(content().string(not(containsString("Not available"))))
                .andExpect(content().string(not(containsString("washroom-available"))))
                .andExpect(content().string(containsString("data-washroom=\"AVAILABLE\"")));
    }

    @Test
    void moreThanTenPumpsShowFirstTenAndAShowMoreButton() throws Exception {
        List<StationResult> twentyFive = new java.util.ArrayList<>();
        for (int i = 0; i < 25; i++) {
            twentyFive.add(station("Pump " + i, "Open", WashroomAvailability.UNKNOWN));
        }
        when(stationSearchService.search(anyDouble(), anyDouble())).thenReturn(new SearchResponse(twentyFive));

        String html = mockMvc.perform(post("/search").param("latitude", "18.55").param("longitude", "73.88"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"showMoreBtn\"")))
                .andExpect(content().string(containsString("Showing 10 of 25 pumps")))
                .andExpect(content().string(containsString("id=\"showLessBtn\" hidden")))   // nothing to collapse yet
                .andReturn().getResponse().getContentAsString();

        // All 25 cards are rendered (so the map gets every pin); only the last 15 start hidden.
        org.junit.jupiter.api.Assertions.assertEquals(25, html.split("class=\"station-card").length - 1);
        org.junit.jupiter.api.Assertions.assertEquals(15, html.split("station-card is-paged-out").length - 1);
    }

    @Test
    void tenOrFewerPumpsHaveNoShowMoreButton() throws Exception {
        when(stationSearchService.search(anyDouble(), anyDouble())).thenReturn(new SearchResponse(List.of(
                station("HP Pitstop", "Open", WashroomAvailability.UNKNOWN))));

        mockMvc.perform(post("/search").param("latitude", "18.55").param("longitude", "73.88"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"showMoreBtn\""))))
                .andExpect(content().string(not(containsString("is-paged-out"))));
    }

    @Test
    void errorResponseHidesSheet() throws Exception {
        when(stationSearchService.search(anyDouble(), anyDouble()))
                .thenReturn(new SearchResponse("Search failed"));

        mockMvc.perform(post("/search").param("latitude", "18.55").param("longitude", "73.88"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Search failed")))
                .andExpect(content().string(not(containsString("has-sheet"))))
                .andExpect(content().string(not(containsString("id=\"resultsSheet\""))));
    }
}
