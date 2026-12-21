package com.travelmind;

import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;

public final class TestPlaces {
    private TestPlaces() {}

    public static Place place(long id, String name, PlaceCategory c, double lat, double lon) {
        Place p = new Place();
        p.setId(id);
        p.setProvider("osm");
        p.setProviderId("node/" + id);
        p.setName(name);
        p.setCategory(c);
        p.setLat(lat);
        p.setLon(lon);
        return p;
    }
}
