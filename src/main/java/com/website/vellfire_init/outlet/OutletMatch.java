package com.website.vellfire_init.outlet;

import com.website.vellfire_init.model.OutletMatchConfidence;

/** A dataset outlet matched to a Google place, with the distance between their coordinates. */
public record OutletMatch(FuelOutlet outlet, double distanceMeters, OutletMatchConfidence confidence) {}
