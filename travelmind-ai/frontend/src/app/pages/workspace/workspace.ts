import { Subscription } from 'rxjs';
import { Component, ElementRef, OnInit, computed, inject, input, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { ActionResult, Day, Meta, Place, ShareLink, Stop, SuggestedAction, Trip, UpdatePreferences, Weather } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { BudgetPanelComponent } from '../../components/budget-panel';
import { ChatPanelComponent } from '../../components/chat-panel';
import { ItineraryPanelComponent, StopMove } from '../../components/itinerary-panel';
import { PlaceCardComponent } from '../../components/place-card';
import { MapFilters, MapSelection, TripMapComponent } from '../../components/trip-map';
import { NavMapState, NavPanelComponent } from '../../components/nav-panel';
import { TripSettingsComponent } from '../../components/trip-settings';
import { WeatherPanelComponent } from '../../components/weather-panel';
import { DAY_COLORS, categoryMeta, costBadge, dateLabel, money, plural } from '../../utils/format';
import { IconComponent } from '../../components/icon';
import { exportTripPdf } from '../../utils/pdf-export';

type Tab = 'itinerary' | 'budget' | 'weather' | 'assistant' | 'explore';

@Component({
  selector: 'app-workspace',
  imports: [
    FormsModule, RouterLink, TripMapComponent, ItineraryPanelComponent, BudgetPanelComponent, WeatherPanelComponent,
    ChatPanelComponent, PlaceCardComponent, TripSettingsComponent, IconComponent, NavPanelComponent,
  ],
  templateUrl: './workspace.html',
  styleUrl: './workspace.scss',
})
export class WorkspacePage implements OnInit {
  readonly id = input.required<string>();
  private api = inject(ApiService);
  private toast = inject(ToastService);
  private router = inject(Router);
  private mapCmp = viewChild(TripMapComponent);

  trip = signal<Trip | null>(null);
  loading = signal(true);
  busy = signal(false);
  busyText = signal('');
  tab = signal<Tab>('itinerary');
  private sideBody = viewChild<ElementRef<HTMLElement>>('sideBody');
  selectedDay = signal<number | null>(null);
  selection = signal<MapSelection | null>(null);
  weather = signal<Weather | null>(null);
  explore = signal<Place[]>([]);
  savedIds = signal(new Set<number>());
  share = signal<ShareLink | null>(null);
  showSettings = signal(false);
  showShare = signal(false);
  alternatives = signal<{ stop: Stop; places: Place[] | null } | null>(null);
  meta = signal<Meta | null>(null);
  mapCenter = signal<{ lat: number; lon: number } | null>(null);
  /** Live places around the map view, loaded as the user pans and zooms. */
  livePlaces = signal(true);
  nearby = signal<Place[]>([]);
  liveNote = signal<string | null>(null);
  exNote = signal<string | null>(null);
  private liveTimer?: ReturnType<typeof setTimeout>;
  private liveSub?: Subscription;
  private lastLiveKey = '';
  panelOpen = signal(true);
  /** On phones the panel is a bottom sheet: just the header, half the screen, or nearly all of it. */
  sheet = signal<'peek' | 'half' | 'full'>('half');
  filtersOpen = signal(false);
  /** Stop-to-stop navigation: which day, and the stop to start at. */
  nav = signal<{ dayId: number; start: number; run: number } | null>(null);
  navMap = signal<NavMapState | null>(null);
  navDay = computed(() => { const n = this.nav(); return n ? this.trip()?.days.find(d => d.id === n.dayId) ?? null : null; });
  Math = Math;
  plural = plural;

  readonly tabs: { key: Tab; label: string; icon: string }[] = [
    { key: 'itinerary', label: 'Plan', icon: 'calendar' },
    { key: 'budget', label: 'Budget', icon: 'wallet' },
    { key: 'weather', label: 'Weather', icon: 'cloud' },
    { key: 'assistant', label: 'Assistant', icon: 'chat' },
    { key: 'explore', label: 'Explore', icon: 'search' },
  ];

  // Map filters
  filterCats = signal(new Set<string>());
  maxPrice = signal<number | null>(null);
  freeOnly = signal(false);
  activeFilters = computed(() => this.filterCats().size + (this.maxPrice() != null ? 1 : 0) + (this.freeOnly() ? 1 : 0));
  hasEstimatedRoutes = computed(() => !!this.trip()?.days.some(d => d.route?.source === 'estimate'));
  filters = computed<MapFilters>(() => ({ categories: this.filterCats(), maxPrice: this.maxPrice(), freeOnly: this.freeOnly(), hideOverBudget: false }));

  // Explore form
  exCategory = 'RESTAURANT';
  exRadius = 3;
  exQuery = '';
  exMaxPrice: number | null = null;
  exNear: 'map' | 'selected' = 'map';
  exLoading = signal(false);

  categories = ['ATTRACTION', 'CULTURE', 'NATURE', 'BEACH', 'RESTAURANT', 'NIGHTLIFE', 'SHOPPING', 'ADVENTURE', 'ACCOMMODATION'];
  catMeta = categoryMeta;
  money = money;
  dateLabel = dateLabel;
  badge = costBadge;

  tripId = computed(() => Number(this.id()));
  selectedStop = computed(() => this.selection()?.stop ?? null);
  selectedPlace = computed(() => this.selection()?.place ?? null);

  ngOnInit(): void {
    this.load();
    this.api.meta().subscribe({ next: m => this.meta.set(m), error: () => undefined });
    this.api.savedPlaces().subscribe({ next: p => this.savedIds.set(new Set(p.map(x => x.id))), error: () => undefined });
    this.api.currentShare(this.tripId()).subscribe({ next: s => this.share.set(s), error: () => undefined });
  }

  load(): void {
    this.api.trip(this.tripId()).subscribe({
      next: t => { this.trip.set(t); this.loading.set(false); },
      error: e => { this.toast.error(e); this.router.navigateByUrl('/trips'); },
    });
  }

  dayColor(n: number): string {
    return DAY_COLORS[(n - 1) % DAY_COLORS.length];
  }

  setTab(t: Tab): void {
    if (t !== this.tab()) this.sideBody()?.nativeElement.scrollTo({ top: 0 });
    this.tab.set(t);
    this.panelOpen.set(true);
    if (this.sheet() === 'peek') this.sheet.set('half');
    if (t === 'weather') this.loadWeather();
  }

  loadWeather(): void {
    this.weather.set(null);
    this.api.weather(this.tripId()).subscribe({
      next: w => this.weather.set(w),
      error: () => this.weather.set({ available: false, coverage: 'The weather service is not available right now.', days: [] }),
    });
  }

  // ------------------------------------------------------------ running changes

  private run(obs: Observable<Trip | ActionResult>, text: string, done?: string): void {
    this.busy.set(true);
    this.busyText.set(text);
    obs.subscribe({
      next: r => {
        const trip = 'trip' in r && 'message' in r ? (r as ActionResult).trip : (r as Trip);
        this.trip.set(trip);
        this.refreshSelection(trip);
        if ('message' in r && 'trip' in r) this.toast.success((r as ActionResult).message);
        else if (done) this.toast.success(done);
        if (this.tab() === 'weather') this.loadWeather();
        this.busy.set(false);
      },
      error: e => { this.toast.error(e); this.busy.set(false); },
    });
  }

  /** Keeps the place card pointing at fresh data after the trip changes. */
  private refreshSelection(trip: Trip): void {
    const sel = this.selection();
    if (!sel) return;
    if (sel.stop) {
      for (const d of trip.days) {
        const s = d.stops.find(x => x.id === sel.stop!.id);
        if (s) { this.selection.set({ place: s.place, stop: s, dayNumber: d.dayNumber }); return; }
      }
      this.selection.set(null);
    }
  }

  generate(): void {
    this.run(this.api.generate(this.tripId()), 'Finding places and building your itinerary…');
  }

  onSelect(sel: MapSelection): void {
    this.selection.set(sel);
    this.filtersOpen.set(false);
  }

  cycleSheet(): void {
    this.sheet.update(s => (s === 'peek' ? 'half' : s === 'half' ? 'full' : 'peek'));
  }

  clearFilters(): void {
    this.filterCats.set(new Set());
    this.maxPrice.set(null);
    this.freeOnly.set(false);
  }

  focusPlace(place: Place): void {
    const t = this.trip();
    if (!t) return;
    for (const d of t.days) {
      const s = d.stops.find(x => x.place.id === place.id);
      if (s) { this.selection.set({ place: s.place, stop: s, dayNumber: d.dayNumber }); break; }
    }
    if (!this.selection() || this.selection()!.place.id !== place.id) this.selection.set({ place, stop: null, dayNumber: null });
    // On phones, drop the sheet so the map and the place card are visible.
    if (window.innerWidth < 900) this.sheet.set('peek');
    this.mapCmp()?.flyTo(place.lat, place.lon);
  }

  removeStop(s: Stop): void {
    this.run(this.api.removeStop(this.tripId(), s.id), 'Removing…', `Removed ${s.place.name}`);
    if (this.selection()?.stop?.id === s.id) this.selection.set(null);
  }

  reorder(e: { day: Day; stopIds: number[] }): void {
    // Show the new order straight away, then sync with the server's recalculated times.
    this.trip.update(t => t && ({
      ...t, days: t.days.map(d => d.id !== e.day.id ? d : { ...d, stops: e.stopIds.map(id => d.stops.find(s => s.id === id)!) }),
    }));
    this.run(this.api.reorder(this.tripId(), e.day.id, e.stopIds), 'Updating route…');
  }

  move(e: StopMove): void {
    this.run(this.api.moveStop(this.tripId(), e.stop.id, e.toDay.id, e.toIndex), 'Moving…',
      `Moved ${e.stop.place.name} to day ${e.toDay.dayNumber}`);
  }

  dayAction(e: { action: 'optimise' | 'rain' | 'regenerate' | 'navigate'; day: Day }): void {
    const id = this.tripId();
    if (e.action === 'navigate') return this.startNav(e.day);
    if (e.action === 'optimise') this.run(this.api.optimise(id, e.day.dayNumber), 'Optimising…');
    if (e.action === 'rain') this.run(this.api.rainPlan(id, e.day.dayNumber), 'Finding indoor options…');
    if (e.action === 'regenerate') this.run(this.api.regenerateDay(id, e.day.dayNumber), `Planning day ${e.day.dayNumber}…`);
  }

  optimiseAll(): void {
    this.run(this.api.optimise(this.tripId()), 'Optimising all days…');
  }

  cheapen(): void {
    this.run(this.api.cheapen(this.tripId()), 'Looking for a cheaper option…');
  }

  fitBudget(): void {
    this.run(this.api.fitBudget(this.tripId()), 'Fitting the plan to your budget…');
  }

  setBudget(amount: number): void {
    this.run(this.api.updatePreferences(this.tripId(), { totalBudget: amount }), 'Updating budget…', 'Budget updated');
  }

  saveSettings(e: { prefs: UpdatePreferences; rebuild: boolean }): void {
    this.showSettings.set(false);
    this.busy.set(true);
    this.busyText.set('Saving…');
    this.api.updatePreferences(this.tripId(), e.prefs).subscribe({
      next: t => {
        this.trip.set(t);
        this.busy.set(false);
        if (e.rebuild) this.generate();
        else this.toast.success('Trip settings saved');
      },
      error: err => { this.toast.error(err); this.busy.set(false); },
    });
  }

  // Place card actions
  setPrice(e: { stop: Stop; price: number }): void {
    this.run(this.api.updateStop(this.tripId(), e.stop.id, { userCostPerPerson: e.price }), 'Saving…', 'Price saved');
  }
  clearPrice(s: Stop): void {
    this.run(this.api.updateStop(this.tripId(), s.id, { clearUserCost: true }), 'Saving…', 'Using the estimate again');
  }
  setVisit(e: { stop: Stop; minutes: number }): void {
    this.run(this.api.updateStop(this.tripId(), e.stop.id, { visitMinutes: e.minutes }), 'Saving…', 'Visit time saved');
  }
  setNotes(e: { stop: Stop; notes: string }): void {
    this.run(this.api.updateStop(this.tripId(), e.stop.id, { notes: e.notes }), 'Saving…', 'Note saved');
  }
  addToDay(e: { place: Place; day: Day }): void {
    this.run(this.api.addStop(this.tripId(), e.day.id, e.place.id), 'Adding…', `Added ${e.place.name} to day ${e.day.dayNumber}`);
    this.explore.update(list => list.filter(p => p.id !== e.place.id));
    this.selection.set(null);
  }
  stayHere(p: Place): void {
    this.run(this.api.setAccommodation(this.tripId(), p.id), 'Updating your stay…', `Staying at ${p.name}`);
  }
  toggleSave(p: Place): void {
    const isSaved = this.savedIds().has(p.id);
    (isSaved ? this.api.unsavePlace(p.id) : this.api.savePlace(p.id)).subscribe({
      next: () => {
        this.savedIds.update(s => { const n = new Set(s); isSaved ? n.delete(p.id) : n.add(p.id); return n; });
        this.toast.success(isSaved ? 'Removed from saved places' : 'Saved to your profile');
      },
      error: e => this.toast.error(e),
    });
  }

  openAlternatives(s: Stop): void {
    this.alternatives.set({ stop: s, places: null });
    this.api.alternatives(this.tripId(), s.id, false).subscribe({
      next: places => this.alternatives.set({ stop: s, places }),
      error: e => { this.toast.error(e); this.alternatives.set(null); },
    });
  }
  swapIn(stop: Stop, p: Place): void {
    this.alternatives.set(null);
    this.run(this.api.replaceStop(this.tripId(), stop.id, p.id), 'Swapping…', `Swapped in ${p.name}`);
  }

  // Assistant actions
  onAssistantAction(a: SuggestedAction): void {
    const id = this.tripId();
    switch (a.type) {
      case 'OPTIMISE': return this.optimiseAll();
      case 'CHEAPEN': return this.cheapen();
      case 'FIT_BUDGET': return this.fitBudget();
      case 'SET_BUDGET':
        if (a.amount) {
          this.busy.set(true);
          this.api.updatePreferences(id, { totalBudget: a.amount }).subscribe({
            next: () => this.fitBudget(),
            error: e => { this.toast.error(e); this.busy.set(false); },
          });
        }
        return;
      case 'RAIN_PLAN': return this.run(this.api.rainPlan(id, a.dayNumber ?? 1), 'Finding indoor options…');
      case 'REGENERATE_DAY': return this.run(this.api.regenerateDay(id, a.dayNumber ?? 1), 'Planning the day…');
    }
  }

  // Live places as the map moves
  onMapMoved(v: { lat: number; lon: number; zoom: number; radiusKm: number }): void {
    this.mapCenter.set({ lat: v.lat, lon: v.lon });
    clearTimeout(this.liveTimer);
    if (!this.livePlaces()) return;
    if (v.zoom < 11.5) {
      this.nearby.set([]);
      this.liveNote.set('Zoom in to see places around here.');
      return;
    }
    this.liveTimer = setTimeout(() => this.loadLive(v), 600);
  }

  toggleLive(): void {
    this.livePlaces.update(v => !v);
    if (!this.livePlaces()) {
      this.liveSub?.unsubscribe();
      this.nearby.set([]);
      this.liveNote.set(null);
    } else {
      this.lastLiveKey = '';
      const c = this.mapCenter();
      if (c) this.loadLive({ ...c, radiusKm: 3 });
    }
  }

  private loadLive(v: { lat: number; lon: number; radiusKm: number }): void {
    const t = this.trip();
    if (!t) return;
    const radiusKm = Math.max(1, Math.min(5, Math.round(v.radiusKm * 10) / 10));
    // Skip tiny moves: same ~300 m cell and radius means the same places.
    const key = `${Math.round(v.lat * 300)}:${Math.round(v.lon * 300)}:${radiusKm}`;
    if (key === this.lastLiveKey) return;
    this.lastLiveKey = key;
    this.liveSub?.unsubscribe();
    this.liveNote.set('Loading places around here…');
    this.liveSub = this.api.searchPlaces({ lat: v.lat, lon: v.lon, radiusKm, currency: t.currency, style: t.travelStyle }).subscribe({
      next: places => {
        this.nearby.set(places);
        this.liveNote.set(places.length ? null : 'No named places around here yet.');
      },
      error: () => {
        // Never a red error for this: the trip itself is fine, there are just no new dots right now.
        this.lastLiveKey = '';
        this.liveNote.set('Live places are taking a break. Your trip still works, try again in a minute.');
      },
    });
  }

  // Explore
  searchNearby(): void {
    const t = this.trip();
    if (!t) return;
    const sel = this.selectedPlace();
    const near = this.exNear === 'selected' && sel ? { lat: sel.lat, lon: sel.lon }
      : this.mapCenter() ?? (t.center ? { lat: t.center[1], lon: t.center[0] } : null);
    if (!near) return;
    this.exLoading.set(true);
    this.exNote.set(null);
    this.api.searchPlaces({
      lat: near.lat, lon: near.lon, categories: this.exCategory ? [this.exCategory] : [], radiusKm: this.exRadius,
      q: this.exQuery, maxPrice: this.exMaxPrice, currency: t.currency, style: t.travelStyle,
    }).subscribe({
      next: places => {
        const used = new Set(t.days.flatMap(d => d.stops.map(s => s.place.id)));
        this.explore.set(places.filter(p => !used.has(p.id)));
        this.exLoading.set(false);
        if (!places.length) this.exNote.set('No places found. Try a bigger radius or another category.');
      },
      error: () => {
        this.exLoading.set(false);
        this.exNote.set("Couldn't load new places right now. Places already on the map still work, so try again in a minute.");
      },
    });
  }

  clearExplore(): void {
    this.explore.set([]);
  }

  toggleCat(c: string): void {
    this.filterCats.update(s => { const n = new Set(s); n.has(c) ? n.delete(c) : n.add(c); return n; });
  }

  // Share and export
  createShare(): void {
    this.showShare.set(true);
    if (this.share()) return;
    this.api.share(this.tripId()).subscribe({ next: s => this.share.set(s), error: e => this.toast.error(e) });
  }
  copyShare(): void {
    const s = this.share();
    if (!s) return;
    navigator.clipboard?.writeText(s.url).then(() => this.toast.success('Link copied'), () => this.toast.show(s.url));
  }
  stopSharing(): void {
    this.api.unshare(this.tripId()).subscribe({
      next: () => { this.share.set(null); this.showShare.set(false); this.toast.success('Sharing turned off'); },
      error: e => this.toast.error(e),
    });
  }
  exportPdf(): void {
    const t = this.trip();
    if (t) exportTripPdf(t);
  }

  // Navigation
  startNav(day?: Day | null, start = 0): void {
    const t = this.trip();
    const d = day ?? t?.days.find(x => x.dayNumber === this.selectedDay()) ?? t?.days.find(x => x.stops.length);
    if (!d || !d.stops.length) { this.toast.show('Add some stops to this day first.'); return; }
    this.selection.set(null);
    this.filtersOpen.set(false);
    this.selectedDay.set(d.dayNumber);
    if (window.innerWidth < 900) this.sheet.set('peek');
    this.nav.update(n => ({ dayId: d.id, start, run: (n?.run ?? 0) + 1 }));
  }

  /** Navigate straight to one stop, e.g. from its place card. */
  navigateTo(stop: Stop): void {
    const d = this.trip()?.days.find(x => x.stops.some(s => s.id === stop.id));
    if (d) this.startNav(d, d.stops.findIndex(s => s.id === stop.id));
  }

  stopNav(): void {
    this.nav.set(null);
    this.navMap.set(null);
  }

  flyToPoint(p: [number, number]): void {
    this.mapCmp()?.flyTo(p[1], p[0]);
  }

  togglePanel(): void {
    this.panelOpen.update(v => !v);
    setTimeout(() => this.mapCmp()?.resize(), 220);
  }
}
