import {
  AfterViewInit, Component, ElementRef, OnDestroy, effect, input, output, signal, viewChild,
} from '@angular/core';
import {
  FullscreenControl, GeoJSONSource, GeolocateControl, LngLatBounds, Map as MlMap, Marker, NavigationControl, ScaleControl,
} from 'maplibre-gl';
import { environment } from '../../environments/environment';
import { Place, Stop, Trip } from '../core/models';
import { DAY_COLORS, categoryMeta } from '../utils/format';

export interface MapFilters {
  categories: Set<string>;
  maxPrice: number | null;
  freeOnly: boolean;
  hideOverBudget: boolean;
}

const FALLBACK_STYLE = {
  version: 8 as const,
  sources: {},
  layers: [{ id: 'bg', type: 'background' as const, paint: { 'background-color': '#0a0f22' } }],
};

interface RouteFeature {
  type: 'Feature';
  properties: { color: string; opacity: number; estimate: boolean };
  geometry: { type: 'LineString'; coordinates: [number, number][] };
}

export interface MapSelection {
  place: Place;
  stop: Stop | null;
  dayNumber: number | null;
}

/** The main workspace: every stop as a marker, routes per day, and optional "explore" results. */
@Component({
  selector: 'app-trip-map',
  template: `
    <div #map class="map"></div>
    @if (styleError()) {
      <div class="map-error">Map tiles couldn't load, so the background map is hidden. Stops and routes still work.</div>
    }
  `,
  styles: [`
    :host { display: block; position: relative; width: 100%; height: 100%; }
    .map { position: absolute; inset: 0; }
    .map-error { position: absolute; bottom: 40px; left: 50%; transform: translateX(-50%); z-index: 3; font-size: 13px; color: #ffe3a6; background: rgba(7,11,26,.9); border: 1px solid rgba(255,210,122,.3); padding: 8px 14px; border-radius: 12px; }
    :host ::ng-deep .maplibregl-canvas { outline: none; }
  `],
})
export class TripMapComponent implements AfterViewInit, OnDestroy {
  readonly trip = input<Trip | null>(null);
  readonly selectedDay = input<number | null>(null);
  readonly filters = input<MapFilters | null>(null);
  readonly explore = input<Place[]>([]);
  /** Places loaded live around the map view, drawn as small dots. */
  readonly nearby = input<Place[]>([]);
  readonly selectedPlaceId = input<number | null>(null);
  readonly select = output<MapSelection>();
  readonly moved = output<{ lat: number; lon: number; zoom: number; radiusKm: number }>();

  private container = viewChild.required<ElementRef<HTMLDivElement>>('map');
  private map?: MlMap;
  private markers: Marker[] = [];
  private loaded = signal(false);
  private lastFitKey = '';
  styleError = signal(false);

  constructor() {
    effect(() => {
      const trip = this.trip();
      const day = this.selectedDay();
      const filters = this.filters();
      const explore = this.explore();
      const selected = this.selectedPlaceId();
      const nearby = this.nearby();
      if (!this.loaded() || !this.map) return;
      this.render(trip, day, filters, explore, selected);
      this.renderNearby(trip, filters, explore, nearby);
    });
  }

  ngAfterViewInit(): void {
    const center = this.trip()?.center ?? [18.4241, -33.9249];
    this.map = new MlMap({
      container: this.container().nativeElement,
      style: environment.mapStyle,
      center: center as [number, number],
      zoom: 12,
      attributionControl: { compact: true },
    });
    this.map.addControl(new NavigationControl({ visualizePitch: true }), 'top-right');
    this.map.addControl(new FullscreenControl(), 'top-right');
    this.map.addControl(new GeolocateControl({}), 'top-right');
    this.map.addControl(new ScaleControl({}), 'bottom-right');
    this.map.on('error', () => {
      // If the tile style can't be fetched (offline, blocked), fall back to a plain background so the
      // markers, routes and the rest of the planner keep working.
      if (!this.loaded() && !this.styleError()) {
        this.styleError.set(true);
        this.map!.setStyle(FALLBACK_STYLE);
      }
    });
    this.map.on('moveend', () => {
      const map = this.map!;
      const c = map.getCenter();
      const radiusKm = c.distanceTo(map.getBounds().getNorthEast()) / 1000;
      this.moved.emit({ lat: c.lat, lon: c.lng, zoom: map.getZoom(), radiusKm });
    });
    this.map.on('click', 'nearby-dots', e => {
      const id = Number(e.features?.[0]?.properties?.['id']);
      const place = this.nearby().find(p => p.id === id);
      if (place) this.select.emit({ place, stop: null, dayNumber: null });
    });
    this.map.on('mouseenter', 'nearby-dots', () => { this.map!.getCanvas().style.cursor = 'pointer'; });
    this.map.on('mouseleave', 'nearby-dots', () => { this.map!.getCanvas().style.cursor = ''; });
    this.map.on('style.load', () => {
      const map = this.map!;
      if (!this.styleError()) this.applyNavyTheme(map);
      if (!map.getSource('routes')) {
        map.addSource('routes', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
        // Road routes are solid with a soft glow. When the routing service was unavailable the line is a
        // straight-line estimate, drawn dotted and thinner so it doesn't look like a real road.
        map.addLayer({
          id: 'routes-glow', type: 'line', source: 'routes', filter: ['!=', ['get', 'estimate'], true],
          layout: { 'line-join': 'round', 'line-cap': 'round' },
          paint: { 'line-color': ['get', 'color'], 'line-width': 12, 'line-blur': 8, 'line-opacity': ['*', 0.45, ['get', 'opacity']] },
        });
        map.addLayer({
          id: 'routes-casing', type: 'line', source: 'routes', filter: ['!=', ['get', 'estimate'], true],
          layout: { 'line-join': 'round', 'line-cap': 'round' },
          paint: { 'line-color': '#04060f', 'line-width': 7, 'line-opacity': ['get', 'opacity'] },
        });
        map.addLayer({
          id: 'routes-line', type: 'line', source: 'routes', filter: ['!=', ['get', 'estimate'], true],
          layout: { 'line-join': 'round', 'line-cap': 'round' },
          paint: { 'line-color': ['get', 'color'], 'line-width': 4, 'line-opacity': ['get', 'opacity'] },
        });
        map.addLayer({
          id: 'routes-estimate', type: 'line', source: 'routes', filter: ['==', ['get', 'estimate'], true],
          layout: { 'line-join': 'round', 'line-cap': 'round' },
          paint: { 'line-color': ['get', 'color'], 'line-width': 3, 'line-opacity': ['*', 0.85, ['get', 'opacity']], 'line-dasharray': [0.1, 2] },
        });
      }
      if (!map.getSource('nearby')) {
        // Live places around the view: light dots under the trip's own markers, coloured by category.
        map.addSource('nearby', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
        map.addLayer({
          id: 'nearby-halo', type: 'circle', source: 'nearby',
          paint: { 'circle-radius': 9, 'circle-color': ['get', 'color'], 'circle-opacity': 0.18, 'circle-blur': 0.6 },
        });
        map.addLayer({
          id: 'nearby-dots', type: 'circle', source: 'nearby',
          paint: {
            'circle-radius': ['interpolate', ['linear'], ['zoom'], 12, 3.5, 16, 6.5],
            'circle-color': ['get', 'color'], 'circle-stroke-color': '#04060f', 'circle-stroke-width': 1.5,
          },
        });
        map.addLayer({
          id: 'nearby-labels', type: 'symbol', source: 'nearby', minzoom: 15,
          layout: { 'text-field': ['get', 'name'], 'text-size': 11, 'text-offset': [0, 1.1], 'text-anchor': 'top', 'text-optional': true },
          paint: { 'text-color': '#c9d6f5', 'text-halo-color': '#04060f', 'text-halo-width': 1.2 },
        });
      }
      this.lastFitKey = '';
      if (this.loaded()) {
        this.render(this.trip(), this.selectedDay(), this.filters(), this.explore(), this.selectedPlaceId());
        this.renderNearby(this.trip(), this.filters(), this.explore(), this.nearby());
      } else {
        this.loaded.set(true);
      }
    });
  }

  ngOnDestroy(): void {
    this.markers.forEach(m => m.remove());
    this.map?.remove();
  }

  /** Lets the parent focus the map on a place, e.g. when a stop is clicked in the list. */
  flyTo(lat: number, lon: number): void {
    this.map?.flyTo({ center: [lon, lat], zoom: Math.max(this.map.getZoom(), 14), speed: 1.4 });
  }

  resize(): void {
    this.map?.resize();
  }

  private render(trip: Trip | null, day: number | null, filters: MapFilters | null, explore: Place[], selected: number | null): void {
    const map = this.map!;
    this.markers.forEach(m => m.remove());
    this.markers = [];
    const bounds = new LngLatBounds();
    let hasBounds = false;
    const features: RouteFeature[] = [];

    if (trip) {
      for (const d of trip.days) {
        const color = DAY_COLORS[(d.dayNumber - 1) % DAY_COLORS.length];
        const focused = day == null || day === d.dayNumber;
        if (d.route?.geometry?.length) {
          features.push({
            type: 'Feature',
            properties: { color, opacity: focused ? 0.9 : 0.15, estimate: d.route.source === 'estimate' },
            geometry: { type: 'LineString', coordinates: d.route.geometry },
          });
        }
        if (!focused) continue;
        d.stops.forEach((s, i) => {
          if (!this.passes(s.place, s.cost.amountPerPerson, filters)) return;
          const el = this.markerEl(String(i + 1), categoryMeta(s.place.category).color, color, s.place.id === selected,
            `Day ${d.dayNumber}, stop ${i + 1}: ${s.place.name}`);
          el.addEventListener('click', ev => {
            ev.stopPropagation();
            this.select.emit({ place: s.place, stop: s, dayNumber: d.dayNumber });
          });
          this.markers.push(new Marker({ element: el, anchor: 'bottom' }).setLngLat([s.place.lon, s.place.lat]).addTo(map));
          bounds.extend([s.place.lon, s.place.lat]);
          hasBounds = true;
        });
      }
      if (trip.accommodation) {
        const a = trip.accommodation;
        const el = this.markerEl('🛏', '#5df0a8', '#5df0a8', a.id === selected, `Stay: ${a.name}`);
        el.classList.add('tm-marker-stay');
        el.addEventListener('click', ev => { ev.stopPropagation(); this.select.emit({ place: a, stop: null, dayNumber: null }); });
        this.markers.push(new Marker({ element: el }).setLngLat([a.lon, a.lat]).addTo(map));
        bounds.extend([a.lon, a.lat]);
        hasBounds = true;
      }
    }

    for (const p of explore) {
      if (!this.passes(p, p.estimatedCost?.amount ?? null, filters)) continue;
      const meta = categoryMeta(p.category);
      const el = document.createElement('button');
      el.className = 'tm-explore' + (p.id === selected ? ' selected' : '');
      el.style.borderColor = meta.color;
      el.textContent = meta.icon;
      el.title = p.name;
      el.setAttribute('aria-label', `${meta.label}: ${p.name}`);
      el.addEventListener('click', ev => { ev.stopPropagation(); this.select.emit({ place: p, stop: null, dayNumber: null }); });
      this.markers.push(new Marker({ element: el }).setLngLat([p.lon, p.lat]).addTo(map));
    }

    (map.getSource('routes') as GeoJSONSource | undefined)?.setData({ type: 'FeatureCollection', features });

    const fitKey = `${trip?.id}:${day}:${trip?.days.map(d => d.stops.length).join(',')}`;
    if (hasBounds && fitKey !== this.lastFitKey) {
      this.lastFitKey = fitKey;
      map.fitBounds(bounds, { padding: { top: 60, bottom: 60, left: 60, right: 60 }, maxZoom: 15, duration: 700 });
    }
  }

  private renderNearby(trip: Trip | null, filters: MapFilters | null, explore: Place[], nearby: Place[]): void {
    const map = this.map!;
    const shown = new Set<number>([...explore.map(p => p.id), ...(trip?.days ?? []).flatMap(d => d.stops.map(s => s.place.id))]);
    if (trip?.accommodation) shown.add(trip.accommodation.id);
    const features = nearby
      .filter(p => !shown.has(p.id) && this.passes(p, p.estimatedCost?.amount ?? null, filters))
      .map(p => ({
        type: 'Feature' as const,
        geometry: { type: 'Point' as const, coordinates: [p.lon, p.lat] },
        properties: { id: p.id, name: p.name, color: categoryMeta(p.category).color },
      }));
    (map.getSource('nearby') as GeoJSONSource | undefined)?.setData({ type: 'FeatureCollection', features });
  }

  /** Tints the dark base map toward the app's navy palette. */
  private applyNavyTheme(map: MlMap): void {
    const set = (id: string, prop: string, value: unknown) => {
      try { (map as unknown as { setPaintProperty(l: string, p: string, v: unknown): void }).setPaintProperty(id, prop, value); } catch { /* layer differs in this style */ }
    };
    for (const l of map.getStyle().layers ?? []) {
      const id = l.id;
      if (l.type === 'background') set(id, 'background-color', '#0a1024');
      else if (l.type === 'fill' && /^water/.test(id)) set(id, 'fill-color', '#050a18');
      else if (l.type === 'fill' && /park/.test(id)) set(id, 'fill-color', '#0d2228');
      else if (l.type === 'fill' && /wood|grass|landcover/.test(id)) set(id, 'fill-color', '#0d1830');
      else if (l.type === 'fill' && /building/.test(id)) set(id, 'fill-color', '#141c38');
      else if (l.type === 'line' && /waterway/.test(id)) set(id, 'line-color', '#0b1630');
      else if (l.type === 'line' && /(road|highway|transportation|bridge|tunnel)/.test(id) && !/casing/.test(id)) set(id, 'line-color', '#26304f');
      else if (l.type === 'symbol') {
        set(id, 'text-color', '#8d99b8');
        set(id, 'text-halo-color', '#060a18');
      }
    }
  }

  private passes(place: Place, cost: number | null, f: MapFilters | null): boolean {
    if (!f) return true;
    if (f.categories.size && !f.categories.has(place.category)) return false;
    if (f.freeOnly && (cost ?? 0) > 0) return false;
    if (f.maxPrice != null && cost != null && cost > f.maxPrice) return false;
    return true;
  }

  private markerEl(label: string, fill: string, ring: string, selected: boolean, title: string): HTMLElement {
    // MapLibre positions the outer element with its own transform, so the pin shape is drawn on an inner element.
    const el = document.createElement('button');
    el.className = 'tm-marker' + (selected ? ' selected' : '');
    el.title = title;
    el.setAttribute('aria-label', title);
    const pin = document.createElement('span');
    pin.className = 'tm-pin';
    pin.style.background = fill;
    pin.style.boxShadow = `0 0 0 3px ${ring}55, 0 0 18px ${fill}88, 0 2px 6px rgba(0,0,0,.5)`;
    const text = document.createElement('span');
    text.className = 'tm-label';
    text.textContent = label;
    pin.appendChild(text);
    el.appendChild(pin);
    return el;
  }
}
