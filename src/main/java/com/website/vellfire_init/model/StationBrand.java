package com.website.vellfire_init.model;

import java.util.regex.Pattern;

/**
 * Fuel retail brand, detected from the station's display name.
 * Used for presentation (badge + company line) and to match a station to the
 * fuel outlet dataset — never for filtering.
 */
public enum StationBrand {

    // Order matters: JIO_BP must be checked before BPCL so "Jio-bp" is not read as BP.
    JIO_BP("JBP", "Jio-bp", "jio-bp", "jio",
            Pattern.compile("\\bjio[\\s-]?bp\\b|\\breliance\\b")),
    INDIAN_OIL("IOC", "Indian Oil Corporation Ltd.", "indian-oil", "iocl",
            Pattern.compile("indian\\s?oil|\\biocl?\\b")),
    HP("HP", "Hindustan Petroleum Corporation Ltd.", "hp", "hpcl",
            Pattern.compile("hindustan\\s+petroleum|\\bhpcl\\b|\\bhp\\b")),
    BPCL("BPCL", "Bharat Petroleum Corporation Ltd.", "bpcl", "bpcl",
            Pattern.compile("bharat\\s+petroleum|\\bbpcl\\b|\\bbp\\b")),
    SHELL("Shell", "Shell India", "shell", null,
            Pattern.compile("\\bshell\\b")),
    NAYARA("NE", "Nayara Energy", "nayara", null,
            Pattern.compile("\\bnayara\\b|\\bessar\\b")),
    UNKNOWN(null, null, "unknown", null, null);

    private final String shortLabel;
    private final String companyName;
    private final String cssModifier;
    private final String datasetSource;
    private final Pattern namePattern;

    StationBrand(String shortLabel, String companyName, String cssModifier,
                 String datasetSource, Pattern namePattern) {
        this.shortLabel = shortLabel;
        this.companyName = companyName;
        this.cssModifier = cssModifier;
        this.datasetSource = datasetSource;
        this.namePattern = namePattern;
    }

    /** Detects the brand from a station name; returns UNKNOWN for null/blank/unmatched names. */
    public static StationBrand fromName(String stationName) {
        if (stationName == null || stationName.isBlank()) return UNKNOWN;
        String normalized = stationName.toLowerCase();
        for (StationBrand brand : values()) {
            if (brand.namePattern != null && brand.namePattern.matcher(normalized).find()) {
                return brand;
            }
        }
        return UNKNOWN;
    }

    /** Maps a fuel outlet dataset {@code source} code (e.g. {@code iocl}) to a brand; UNKNOWN if unmapped. */
    public static StationBrand fromDatasetSource(String source) {
        if (source == null || source.isBlank()) return UNKNOWN;
        for (StationBrand brand : values()) {
            if (source.equalsIgnoreCase(brand.datasetSource)) {
                return brand;
            }
        }
        return UNKNOWN;
    }

    /** Text shown inside the badge, or null for UNKNOWN (template falls back to initials). */
    public String getShortLabel() { return shortLabel; }

    /** Full company name, or null for UNKNOWN. */
    public String getCompanyName() { return companyName; }

    /** Suffix for the {@code brand-badge--*} CSS class. */
    public String getCssModifier() { return cssModifier; }

    /**
     * Web path of the brand logo ({@code static/img/brands/<cssModifier>.png}), or null for
     * UNKNOWN — the template then falls back to the initials badge.
     */
    public String getLogoPath() {
        return this == UNKNOWN ? null : "/img/brands/" + cssModifier + ".png";
    }

    /**
     * The fuel outlet dataset {@code source} code for this brand, or null when the dataset
     * does not cover it (Shell, Nayara) or the brand is UNKNOWN.
     */
    public String getDatasetSource() { return datasetSource; }
}
