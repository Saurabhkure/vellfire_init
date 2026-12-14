package com.website.vellfire_init.outlet;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Streams a GeoJSON FeatureCollection of fuel outlets one feature at a time, so the
 * whole document is never held in memory as a tree.
 *
 * Only Point features with valid coordinates are kept. Properties other than the ones
 * read here (e.g. {@code operator}, {@code address}) are ignored.
 */
public class FuelOutletGeoJsonReader {

    public record Result(List<FuelOutlet> outlets, int skipped) {}

    private final ObjectMapper objectMapper;
    // Fuel/amenity tokens repeat across ~86k outlets; share one String instance per token.
    private final Map<String, String> tokenPool = new HashMap<>();

    public FuelOutletGeoJsonReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Result read(InputStream in) throws IOException {
        List<FuelOutlet> outlets = new ArrayList<>();
        int skipped = 0;
        boolean sawFeatures = false;

        try (JsonParser parser = objectMapper.getFactory().createParser(in)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IOException("Expected a GeoJSON FeatureCollection object");
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                JsonToken value = parser.nextToken();
                if (!"features".equals(field)) {
                    parser.skipChildren();
                    continue;
                }
                if (value != JsonToken.START_ARRAY) {
                    throw new IOException("GeoJSON \"features\" must be an array");
                }
                sawFeatures = true;
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    JsonNode feature = objectMapper.readTree(parser);
                    FuelOutlet outlet = toOutlet(feature);
                    if (outlet != null) {
                        outlets.add(outlet);
                    } else {
                        skipped++;
                    }
                }
            }
        }

        if (!sawFeatures) {
            throw new IOException("GeoJSON document has no \"features\" array");
        }
        return new Result(outlets, skipped);
    }

    private FuelOutlet toOutlet(JsonNode feature) {
        if (feature == null || !feature.isObject()) return null;
        JsonNode geometry = feature.path("geometry");
        JsonNode coordinates = geometry.path("coordinates");
        if (!"Point".equals(geometry.path("type").asText()) || !coordinates.isArray() || coordinates.size() < 2
                || !coordinates.get(0).isNumber() || !coordinates.get(1).isNumber()) {
            return null;
        }
        double lng = coordinates.get(0).asDouble();
        double lat = coordinates.get(1).asDouble();
        if (!GeoDistance.isValidCoordinate(lat, lng)) return null;

        JsonNode p = feature.path("properties");
        JsonNode coco = p.path("is_coco");
        return new FuelOutlet(
                text(p, "source_id"),
                lat,
                lng,
                pooled(text(p, "source")),
                pooled(text(p, "brand")),
                coco.isBoolean() ? coco.booleanValue() : null,
                tokens(p.path("fuels")),
                tokens(p.path("fuel_brands")),
                tokens(p.path("amenities")));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    private List<String> tokens(JsonNode array) {
        if (!array.isArray() || array.isEmpty()) return List.of();
        List<String> result = new ArrayList<>(array.size());
        for (JsonNode item : array) {
            if (item.isTextual() && !item.asText().isBlank()) {
                result.add(pooled(item.asText().trim()));
            }
        }
        return result;
    }

    private String pooled(String value) {
        return value == null ? null : tokenPool.computeIfAbsent(value, v -> v);
    }
}
