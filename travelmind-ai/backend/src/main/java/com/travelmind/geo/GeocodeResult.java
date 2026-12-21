package com.travelmind.geo;

public record GeocodeResult(String name, String displayName, double lat, double lon, String country) {}
