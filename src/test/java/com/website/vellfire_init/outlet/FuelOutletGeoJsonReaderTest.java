package com.website.vellfire_init.outlet;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelOutletGeoJsonReaderTest {

    private final FuelOutletGeoJsonReader reader = new FuelOutletGeoJsonReader(new ObjectMapper());

    @Test
    void readsPointFeaturesAndSkipsInvalidOnes() throws IOException {
        FuelOutletGeoJsonReader.Result result;
        try (InputStream in = getClass().getResourceAsStream("/fuel-outlets/test-outlets.geojson")) {
            result = reader.read(in);
        }

        assertEquals(2, result.outlets().size());
        assertEquals(3, result.skipped(), "null geometry, LineString and out-of-range point are skipped");

        FuelOutlet iocl = result.outlets().get(0);
        assertEquals("T-IOCL-1", iocl.sourceId());
        assertEquals("iocl", iocl.source());
        assertEquals("Indian Oil", iocl.brand());
        assertEquals(18.5, iocl.latitude(), 1e-9);
        assertEquals(73.9, iocl.longitude(), 1e-9);
        assertEquals(Boolean.TRUE, iocl.coco());
        assertEquals(List.of("diesel", "petrol", "cng"), iocl.fuels());
        assertEquals(List.of("xp95"), iocl.fuelBrands());
        assertEquals(List.of("toilet", "free_air"), iocl.amenities());

        FuelOutlet hpcl = result.outlets().get(1);
        assertNull(hpcl.coco(), "missing is_coco stays unknown");
        assertTrue(hpcl.amenities().isEmpty());
    }

    @Test
    void rejectsDocumentWithoutFeatures() {
        assertThrows(IOException.class, () -> reader.read(json("{\"type\":\"FeatureCollection\"}")));
        assertThrows(IOException.class, () -> reader.read(json("{\"features\":{}}")));
        assertThrows(IOException.class, () -> reader.read(json("[]")));
    }

    private static InputStream json(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
