-- Records which bundled place files have been loaded, so they load once.
CREATE TABLE place_seed_loads (
    name      VARCHAR(100) PRIMARY KEY,
    loaded_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- v4 bundled Cape Town with made-up ids ("seed"/"ct-..."). The new Western Cape file uses real
-- OpenStreetMap ids, so drop the old rows that no trip or saved list uses.
DELETE FROM places
WHERE provider = 'seed'
  AND id NOT IN (SELECT place_id FROM itinerary_stops)
  AND id NOT IN (SELECT accommodation_place_id FROM trips WHERE accommodation_place_id IS NOT NULL)
  AND id NOT IN (SELECT place_id FROM saved_places);
