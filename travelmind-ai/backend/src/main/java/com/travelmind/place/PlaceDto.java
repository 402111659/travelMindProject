package com.travelmind.place;

import com.travelmind.budget.CostEstimate;

public record PlaceDto(Long id, String name, String category, double lat, double lon, String address,
                       String website, String phone, String openingHours, String cuisine, String imageUrl,
                       String description, boolean indoor, String osmUrl, String directionsUrl,
                       CostEstimate estimatedCost, Double distanceKm) {

    public static PlaceDto of(Place p, CostEstimate cost, Double distanceKm) {
        String[] parts = p.getProviderId().split("/");
        // Bundled places have no OpenStreetMap id, so link to their spot on the map instead.
        String osmUrl = parts.length == 2 && java.util.Set.of("node", "way", "relation").contains(parts[0]) ? "https://www.openstreetmap.org/" + parts[0] + "/" + parts[1]
                : "https://www.openstreetmap.org/?mlat=" + p.getLat() + "&mlon=" + p.getLon() + "#map=18/" + p.getLat() + "/" + p.getLon();
        String directions = "https://www.google.com/maps/dir/?api=1&destination=" + p.getLat() + "," + p.getLon();
        return new PlaceDto(p.getId(), p.getName(), p.getCategory().name(), p.getLat(), p.getLon(), p.getAddress(),
                p.getWebsite(), p.getPhone(), p.getOpeningHours(), p.getCuisine(), p.getImageUrl(),
                p.getDescription(), p.isIndoor(), osmUrl, directions, cost, distanceKm);
    }
}
