package com.travelmind.geo;

import com.travelmind.place.Place;
import com.travelmind.place.PlaceCategory;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/** Turns OpenStreetMap tags into our categories and place fields. */
public final class OsmTagMapper {
    private OsmTagMapper() {}

    public static PlaceCategory categorize(Map<String, String> t) {
        String tourism = t.getOrDefault("tourism", "");
        String amenity = t.getOrDefault("amenity", "");
        String leisure = t.getOrDefault("leisure", "");
        String natural = t.getOrDefault("natural", "");
        String shop = t.getOrDefault("shop", "");

        if (Set.of("hotel", "guest_house", "hostel", "apartment", "motel").contains(tourism)) return PlaceCategory.ACCOMMODATION;
        if (Set.of("zoo", "aquarium", "theme_park").contains(tourism) || leisure.equals("water_park")) return PlaceCategory.ADVENTURE;
        if (natural.equals("beach")) return PlaceCategory.BEACH;
        if (Set.of("museum", "gallery").contains(tourism) || t.containsKey("historic")
                || Set.of("theatre", "arts_centre").contains(amenity)) return PlaceCategory.CULTURE;
        if (Set.of("restaurant", "cafe", "fast_food").contains(amenity)) return PlaceCategory.RESTAURANT;
        if (Set.of("bar", "pub", "nightclub").contains(amenity)) return PlaceCategory.NIGHTLIFE;
        if (Set.of("mall", "department_store").contains(shop) || amenity.equals("marketplace")) return PlaceCategory.SHOPPING;
        if (Set.of("park", "nature_reserve", "garden").contains(leisure) || Set.of("peak", "waterfall").contains(natural)
                || t.getOrDefault("boundary", "").equals("national_park")) return PlaceCategory.NATURE;
        if (Set.of("attraction", "viewpoint", "wine_cellar").contains(tourism) || "winery".equals(t.get("craft"))) return PlaceCategory.ATTRACTION;
        return null;
    }

    public static boolean isIndoor(PlaceCategory c, Map<String, String> t) {
        if ("yes".equals(t.get("indoor"))) return true;
        return switch (c) {
            case CULTURE -> !t.containsKey("historic") || "yes".equals(t.get("building"));
            case RESTAURANT, NIGHTLIFE, SHOPPING, ACCOMMODATION -> true;
            case ADVENTURE -> "aquarium".equals(t.get("tourism"));
            default -> false;
        };
    }

    public static void apply(OsmPlace src, Place p) {
        Map<String, String> t = src.tags();
        p.setProvider("osm");
        p.setProviderId(src.providerId());
        p.setName(trim(src.name(), 255));
        p.setCategory(src.category());
        p.setLat(src.lat());
        p.setLon(src.lon());
        p.setAddress(trim(address(t), 500));
        p.setWebsite(trim(first(t, "website", "contact:website", "url"), 500));
        p.setPhone(trim(first(t, "phone", "contact:phone"), 100));
        p.setOpeningHours(trim(t.get("opening_hours"), 500));
        p.setFee(trim(t.get("fee"), 100));
        p.setCharge(trim(t.get("charge"), 100));
        p.setCuisine(trim(t.get("cuisine"), 200));
        p.setWikidata(trim(t.get("wikidata"), 30));
        p.setImageUrl(trim(image(t), 1000));
        p.setDescription(trim(first(t, "description", "description:en"), 1000));
        p.setIndoor(isIndoor(src.category(), t));
        p.setFetchedAt(Instant.now());
    }

    static String image(Map<String, String> t) {
        String image = t.get("image");
        if (image != null && image.startsWith("https://")) return image;
        String commons = t.get("wikimedia_commons");
        if (commons != null && commons.startsWith("File:")) {
            return "https://commons.wikimedia.org/wiki/Special:FilePath/"
                    + URLEncoder.encode(commons.substring(5), StandardCharsets.UTF_8).replace("+", "%20") + "?width=640";
        }
        return null;
    }

    static String address(Map<String, String> t) {
        String street = t.get("addr:street");
        if (street == null) return t.get("addr:full");
        String house = t.get("addr:housenumber");
        String city = t.get("addr:city");
        return (house != null ? house + " " : "") + street + (city != null ? ", " + city : "");
    }

    private static String first(Map<String, String> t, String... keys) {
        for (String k : keys) {
            String v = t.get(k);
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }

    private static String trim(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }
}
