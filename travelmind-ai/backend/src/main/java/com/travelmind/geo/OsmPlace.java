package com.travelmind.geo;

import com.travelmind.place.PlaceCategory;
import java.util.Map;

/** A place read from OpenStreetMap, before it is stored. providerId looks like "node/123". */
public record OsmPlace(String providerId, String name, PlaceCategory category, double lat, double lon,
                       Map<String, String> tags) {}
