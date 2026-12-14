package com.website.vellfire_init.model;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public class RouteSearchRequest {

    @NotNull
    @DecimalMin("-90.0") @DecimalMax("90.0")
    private Double sourceLat;

    @NotNull
    @DecimalMin("-180.0") @DecimalMax("180.0")
    private Double sourceLng;

    @NotNull
    @DecimalMin("-90.0") @DecimalMax("90.0")
    private Double destLat;

    @NotNull
    @DecimalMin("-180.0") @DecimalMax("180.0")
    private Double destLng;

    public Double getSourceLat() { return sourceLat; }
    public void setSourceLat(Double sourceLat) { this.sourceLat = sourceLat; }

    public Double getSourceLng() { return sourceLng; }
    public void setSourceLng(Double sourceLng) { this.sourceLng = sourceLng; }

    public Double getDestLat() { return destLat; }
    public void setDestLat(Double destLat) { this.destLat = destLat; }

    public Double getDestLng() { return destLng; }
    public void setDestLng(Double destLng) { this.destLng = destLng; }
}
