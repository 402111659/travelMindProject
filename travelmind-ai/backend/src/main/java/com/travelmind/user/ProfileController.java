package com.travelmind.user;

import com.travelmind.common.ApiException;
import com.travelmind.common.CurrentUser;
import com.travelmind.place.SavedPlaceRepository;
import com.travelmind.trip.TripRepository;
import com.travelmind.user.UserDtos.ProfileStats;
import com.travelmind.user.UserDtos.UpdateProfileRequest;
import com.travelmind.user.UserDtos.UserDto;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ProfileController {

    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");
    private static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;

    private final UserRepository users;
    private final TripRepository trips;
    private final SavedPlaceRepository savedPlaces;

    public ProfileController(UserRepository users, TripRepository trips, SavedPlaceRepository savedPlaces) {
        this.users = users;
        this.trips = trips;
        this.savedPlaces = savedPlaces;
    }

    @GetMapping("/api/me")
    @Transactional(readOnly = true)
    public UserDto me() {
        return toDto(current());
    }

    @PutMapping("/api/me")
    @Transactional
    public UserDto update(@Valid @RequestBody UpdateProfileRequest req) {
        User u = current();
        u.setName(req.name().trim());
        u.setBio(blankToNull(req.bio()));
        u.setHomeCity(blankToNull(req.homeCity()));
        if (req.preferredCurrency() != null) {
            u.setPreferredCurrency(req.preferredCurrency());
        }
        u.setTravelStyle(blankToNull(req.travelStyle()));
        u.setFavouriteInterests(req.favouriteInterests() == null ? null
                : String.join(",", req.favouriteInterests().stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
        return toDto(u);
    }

    @PostMapping(value = "/api/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public UserDto uploadAvatar(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw ApiException.badRequest("Choose an image to upload");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "Profile pictures can be at most 2 MB");
        }
        byte[] bytes = file.getBytes();
        String type = ImageSniffer.detect(bytes);
        if (type == null || !IMAGE_TYPES.contains(type)) {
            throw ApiException.badRequest("Upload a PNG, JPEG or WebP image");
        }
        User u = current();
        u.setAvatar(bytes);
        u.setAvatarContentType(type);
        u.setAvatarUpdatedAt(Instant.now());
        return toDto(u);
    }

    @DeleteMapping("/api/me/avatar")
    @Transactional
    public UserDto deleteAvatar() {
        User u = current();
        u.setAvatar(null);
        u.setAvatarContentType(null);
        u.setAvatarUpdatedAt(null);
        return toDto(u);
    }

    /** Public so that <img> tags work without a token; only the picture is exposed. */
    @GetMapping("/api/users/{id}/avatar")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> avatar(@PathVariable long id) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getAvatar() == null) {
            throw ApiException.notFound("Avatar");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(u.getAvatarContentType()))
                .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .body(u.getAvatar());
    }

    private User current() {
        return users.findById(CurrentUser.id()).orElseThrow(() -> ApiException.notFound("User"));
    }

    private UserDto toDto(User u) {
        long tripCount = trips.countByUserId(u.getId());
        long upcoming = trips.countByUserIdAndStartDateAfter(u.getId(), LocalDate.now().minusDays(1));
        long saved = savedPlaces.countByIdUserId(u.getId());
        long destinations = trips.countDistinctDestinations(u.getId());
        return UserDto.of(u, new ProfileStats(tripCount, upcoming, saved, destinations));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
