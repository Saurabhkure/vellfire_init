package com.website.vellfire_init.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class GoogleMapsLinksTest {

    @Test
    void buildsDocumentedMapsUrlWithPlaceIdAndCoordinateFallback() {
        assertEquals(
                "https://www.google.com/maps/search/?api=1&query=18.552900%2C73.879700"
                        + "&query_place_id=ChIJXWa-ZADBwjsRvNzhMJnn0y4",
                GoogleMapsLinks.placeUrl("ChIJXWa-ZADBwjsRvNzhMJnn0y4", 18.5529, 73.8797));
    }

    @Test
    void neverUsesTheUndocumentedPlaceIdQueryForm() {
        String url = GoogleMapsLinks.placeUrl("ChIJabc", 1.0, 2.0);
        assertFalse(url.contains("q=place_id:"), url);
    }

    @Test
    void encodesUnsafeCharactersInPlaceId() {
        String url = GoogleMapsLinks.placeUrl("a b&c", 0, 0);
        assertEquals("https://www.google.com/maps/search/?api=1&query=0.000000%2C0.000000&query_place_id=a+b%26c", url);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void returnsNullWithoutPlaceId(String placeId) {
        assertNull(GoogleMapsLinks.placeUrl(placeId, 18.5, 73.8));
    }
}
