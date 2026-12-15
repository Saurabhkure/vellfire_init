package com.website.vellfire_init.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Builds Google Maps "Maps URLs" links (https://developers.google.com/maps/documentation/urls).
 * This documented format opens correctly in desktop browsers and in the Google Maps app on
 * Android and iOS — unlike the undocumented {@code /maps/place/?q=place_id:...} form, which the
 * iOS app treats as a literal search for "place_id:..." and returns no results.
 */
public final class GoogleMapsLinks {

    private static final String SEARCH_URL = "https://www.google.com/maps/search/?api=1";

    private GoogleMapsLinks() {}

    /**
     * Link to a specific place. {@code query_place_id} identifies the place; the coordinates in
     * {@code query} are the required fallback Google uses if the place ID can't be resolved.
     *
     * @return the URL, or null when there is no place ID
     */
    public static String placeUrl(String placeId, double latitude, double longitude) {
        if (placeId == null || placeId.isBlank()) return null;
        String query = String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude);
        return SEARCH_URL
                + "&query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&query_place_id=" + URLEncoder.encode(placeId, StandardCharsets.UTF_8);
    }
}
