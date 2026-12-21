package com.travelmind.trip;

import com.travelmind.common.CurrentUser;
import com.travelmind.place.PlaceDto;
import com.travelmind.trip.TripDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripService service;

    public TripController(TripService service) {
        this.service = service;
    }

    @GetMapping
    public List<TripSummaryDto> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TripDto create(@Valid @RequestBody CreateTripRequest req) {
        return service.create(CurrentUser.id(), req);
    }

    @GetMapping("/{tripId}")
    public TripDto get(@PathVariable long tripId) {
        return service.get(CurrentUser.id(), tripId);
    }

    @DeleteMapping("/{tripId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long tripId) {
        service.delete(CurrentUser.id(), tripId);
    }

    @PatchMapping("/{tripId}/preferences")
    public TripDto updatePreferences(@PathVariable long tripId, @Valid @RequestBody UpdatePreferencesRequest req) {
        return service.updatePreferences(CurrentUser.id(), tripId, req);
    }

    @PostMapping("/{tripId}/generate")
    public ActionResult generate(@PathVariable long tripId) {
        return service.generate(CurrentUser.id(), tripId);
    }

    @PostMapping("/{tripId}/days/{dayNumber}/regenerate")
    public ActionResult regenerateDay(@PathVariable long tripId, @PathVariable int dayNumber) {
        return service.regenerateDay(CurrentUser.id(), tripId, dayNumber);
    }

    @PostMapping("/{tripId}/days/{dayNumber}/rain-plan")
    public ActionResult rainPlan(@PathVariable long tripId, @PathVariable int dayNumber) {
        return service.rainPlan(CurrentUser.id(), tripId, dayNumber);
    }

    @PostMapping("/{tripId}/optimise")
    public ActionResult optimise(@PathVariable long tripId, @RequestParam(required = false) Integer day) {
        return service.optimise(CurrentUser.id(), tripId, day);
    }

    @PostMapping("/{tripId}/cheapen")
    public ActionResult cheapen(@PathVariable long tripId) {
        return service.cheapen(CurrentUser.id(), tripId);
    }

    @PostMapping("/{tripId}/fit-budget")
    public ActionResult fitBudget(@PathVariable long tripId) {
        return service.fitBudget(CurrentUser.id(), tripId);
    }

    @PostMapping("/{tripId}/days/{dayId}/stops")
    public TripDto addStop(@PathVariable long tripId, @PathVariable long dayId, @Valid @RequestBody AddStopRequest req) {
        return service.addStop(CurrentUser.id(), tripId, dayId, req);
    }

    @PutMapping("/{tripId}/days/{dayId}/order")
    public TripDto reorder(@PathVariable long tripId, @PathVariable long dayId, @Valid @RequestBody ReorderRequest req) {
        return service.reorder(CurrentUser.id(), tripId, dayId, req);
    }

    @DeleteMapping("/{tripId}/stops/{stopId}")
    public TripDto removeStop(@PathVariable long tripId, @PathVariable long stopId) {
        return service.removeStop(CurrentUser.id(), tripId, stopId);
    }

    @PatchMapping("/{tripId}/stops/{stopId}")
    public TripDto updateStop(@PathVariable long tripId, @PathVariable long stopId, @Valid @RequestBody UpdateStopRequest req) {
        return service.updateStop(CurrentUser.id(), tripId, stopId, req);
    }

    @PostMapping("/{tripId}/stops/{stopId}/move")
    public TripDto moveStop(@PathVariable long tripId, @PathVariable long stopId, @Valid @RequestBody MoveStopRequest req) {
        return service.moveStop(CurrentUser.id(), tripId, stopId, req);
    }

    @PostMapping("/{tripId}/stops/{stopId}/replace")
    public TripDto replaceStop(@PathVariable long tripId, @PathVariable long stopId, @Valid @RequestBody ReplaceStopRequest req) {
        return service.replaceStop(CurrentUser.id(), tripId, stopId, req);
    }

    @GetMapping("/{tripId}/stops/{stopId}/alternatives")
    public List<PlaceDto> alternatives(@PathVariable long tripId, @PathVariable long stopId,
                                       @RequestParam(defaultValue = "false") boolean cheaperOnly) {
        return service.alternatives(CurrentUser.id(), tripId, stopId, cheaperOnly);
    }

    @PutMapping("/{tripId}/accommodation")
    public TripDto setAccommodation(@PathVariable long tripId, @RequestBody Map<String, Long> body) {
        return service.setAccommodation(CurrentUser.id(), tripId, body.get("placeId"));
    }

    @GetMapping("/{tripId}/weather")
    public WeatherDto weather(@PathVariable long tripId) {
        return service.weather(CurrentUser.id(), tripId);
    }
}
