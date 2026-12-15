package com.website.vellfire_init.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StationBrandTest {

    @ParameterizedTest
    @CsvSource({
            "IndianOil - Singh Fuel Station,          INDIAN_OIL",
            "Indian Oil Petrol Pump,                  INDIAN_OIL",
            "IOCL COCO Outlet,                        INDIAN_OIL",
            "Hindustan Petroleum Corporation Limited, HP",
            "HP Pitstop,                              HP",
            "HPCL Petrol Pump,                        HP",
            "Bharat Petroleum - Scammer Petrol Pump,  BPCL",
            "BPCL Fuel Station,                       BPCL",
            "Jio-bp Mobility Station,                 JIO_BP",
            "Jio bp Pune,                             JIO_BP",
            "Reliance Petrol Pump,                    JIO_BP",
            "Shell Petrol Pump,                       SHELL",
            "Nayara Energy Fuel Station,              NAYARA",
            "Essar Petrol Pump,                       NAYARA"
    })
    void detectsBrandFromName(String name, StationBrand expected) {
        assertEquals(expected, StationBrand.fromName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Singh Fuel Station", "Shellac Traders", "Bharat Service Centre", "Champion Petrol"})
    void unmatchedNamesAreUnknown(String name) {
        assertEquals(StationBrand.UNKNOWN, StationBrand.fromName(name));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankNamesAreUnknown(String name) {
        assertEquals(StationBrand.UNKNOWN, StationBrand.fromName(name));
    }

    @ParameterizedTest
    @CsvSource({
            "iocl, INDIAN_OIL",
            "BPCL, BPCL",
            "hpcl, HP",
            "jio,  JIO_BP"
    })
    void mapsDatasetSourceToBrand(String source, StationBrand expected) {
        assertEquals(expected, StationBrand.fromDatasetSource(source));
        assertEquals(source.toLowerCase(), expected.getDatasetSource());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"shell", "nayara", "other"})
    void unmappedDatasetSourcesAreUnknown(String source) {
        assertEquals(StationBrand.UNKNOWN, StationBrand.fromDatasetSource(source));
    }

    @Test
    void everyKnownBrandHasALogoFileOnTheClasspath() {
        for (StationBrand brand : StationBrand.values()) {
            if (brand == StationBrand.UNKNOWN) {
                assertEquals(null, brand.getLogoPath());
                continue;
            }
            String path = brand.getLogoPath();
            assertEquals("/img/brands/" + brand.getCssModifier() + ".png", path);
            assertTrue(getClass().getResource("/static" + path) != null, "Missing logo file for " + brand + ": " + path);
        }
    }

    @Test
    void relianceStationsUseTheJioBpLogo() {
        assertEquals("/img/brands/jio-bp.png", StationBrand.fromName("Reliance Petrol Pump").getLogoPath());
    }

    @Test
    void stationResultShowsNoSampleValuesWithoutData() {
        StationResult station = new StationResult();
        assertTrue(station.getDisplayAmenities().isEmpty());
        assertTrue(station.getDisplayFuelTypes().isEmpty());
        assertEquals(0, station.getMoreAmenitiesCount());

        station.setAmenities(List.of("Washroom", "Drinking Water", "Free Air", "Parking", "ATM"));
        station.setFuelTypes(List.of("Petrol", "Diesel"));
        assertEquals(List.of("Washroom", "Drinking Water"), station.getAmenityPreview());
        assertEquals(3, station.getMoreAmenitiesCount());
        assertEquals(List.of("Free Air", "Parking", "ATM"), station.getMoreAmenities());
        assertEquals(List.of("Petrol", "Diesel"), station.getFuelTypePreview());
        assertEquals(0, station.getMoreFuelTypesCount());
    }

    @Test
    void stationResultPrefersNameBrandOverDatasetBrand() {
        StationResult station = new StationResult();
        station.setName("HP Pitstop");
        station.setDatasetBrand(StationBrand.INDIAN_OIL);
        assertEquals(StationBrand.HP, station.getBrand());

        station.setName("Singh Fuel Station");
        assertEquals(StationBrand.INDIAN_OIL, station.getBrand());
    }
}
