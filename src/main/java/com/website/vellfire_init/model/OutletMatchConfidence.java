package com.website.vellfire_init.model;

/** How a Google place was matched to an outlet in the fuel outlet dataset. */
public enum OutletMatchConfidence {
    /** Brand detected from the Google name agrees with the outlet, and the outlet is close by. */
    CONFIRMED,
    /**
     * Brand could not be detected from the Google name and the outlet is very close by, or the
     * only match is a nearby CNG-only record.
     */
    LIKELY
}
