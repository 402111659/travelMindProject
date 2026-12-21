package com.travelmind.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class UserDtos {
    private UserDtos() {}

    public record UserDto(Long id, String name, String email, String role, String preferredCurrency, String bio,
                          String homeCity, String travelStyle, List<String> favouriteInterests, String avatarUrl,
                          Instant createdAt, ProfileStats stats) {

        public static UserDto of(User u, ProfileStats stats) {
            String avatarUrl = u.getAvatarUpdatedAt() == null ? null
                    : "/api/users/" + u.getId() + "/avatar?v=" + u.getAvatarUpdatedAt().toEpochMilli();
            List<String> interests = u.getFavouriteInterests() == null || u.getFavouriteInterests().isBlank()
                    ? List.of() : List.of(u.getFavouriteInterests().split(","));
            return new UserDto(u.getId(), u.getName(), u.getEmail(), u.getRole().name(), u.getPreferredCurrency(),
                    u.getBio(), u.getHomeCity(), u.getTravelStyle(), interests, avatarUrl, u.getCreatedAt(), stats);
        }
    }

    public record ProfileStats(long trips, long upcomingTrips, long savedPlaces, long countriesOrCities) {}

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String bio,
            @Size(max = 120) String homeCity,
            @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter currency code") String preferredCurrency,
            @Pattern(regexp = "^(BUDGET|MODERATE|LUXURY)?$") String travelStyle,
            @Size(max = 12) List<@Size(max = 30) String> favouriteInterests) {}
}
