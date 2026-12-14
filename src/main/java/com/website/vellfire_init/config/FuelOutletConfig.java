package com.website.vellfire_init.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.website.vellfire_init.outlet.FuelOutletGeoJsonReader;
import com.website.vellfire_init.outlet.FuelOutletIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * Loads the bundled India Fuel Outlets dataset into memory once at startup.
 *
 * If the file is missing or unreadable the app still starts with an empty index;
 * stations then show fuel types and amenities as not available.
 */
@Configuration
public class FuelOutletConfig {

    private static final Logger log = LoggerFactory.getLogger(FuelOutletConfig.class);

    @Bean
    public FuelOutletIndex fuelOutletIndex(
            ObjectMapper objectMapper,
            @Value("${app.outlets.enabled:true}") boolean enabled,
            @Value("${app.outlets.location:classpath:fuel-outlets/fuel_outlets_india.geojson.gz}") Resource location) {

        if (!enabled) {
            log.info("Fuel outlet dataset disabled (app.outlets.enabled=false)");
            return FuelOutletIndex.empty();
        }

        long start = System.nanoTime();
        try (InputStream in = open(location)) {
            FuelOutletGeoJsonReader.Result result = new FuelOutletGeoJsonReader(objectMapper).read(in);
            FuelOutletIndex index = FuelOutletIndex.of(result.outlets());
            log.info("Loaded {} fuel outlets ({} skipped) into {} grid cells from {} in {} ms",
                    index.size(), result.skipped(), index.cellCount(), location.getDescription(),
                    (System.nanoTime() - start) / 1_000_000);
            return index;
        } catch (IOException | RuntimeException ex) {
            log.error("Could not load fuel outlet dataset from {}; fuel types and amenities will show as not available",
                    location.getDescription(), ex);
            return FuelOutletIndex.empty();
        }
    }

    private static InputStream open(Resource location) throws IOException {
        InputStream in = location.getInputStream();
        String name = location.getFilename();
        if (name == null || !name.endsWith(".gz")) return in;
        try {
            return new GZIPInputStream(in, 64 * 1024);
        } catch (IOException ex) {
            in.close();
            throw ex;
        }
    }
}
