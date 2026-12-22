import { Component, OnDestroy, OnInit, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { ApiService } from '../core/api.service';
import { Day, DirectionStep, Directions, Place, Trip } from '../core/models';
import { DAY_COLORS, categoryMeta, minutes } from '../utils/format';
import { IconComponent } from './icon';

/** What the map needs to draw while navigating. */
export interface NavMapState {
  /** Changes whenever a new route is loaded, so the map knows when to re-fit. */
  key: string;
  geometry: [number, number][];
  estimate: boolean;
  user: [number, number] | null;
  target: [number, number];
  follow: boolean;
}

type GpsState = 'waiting' | 'on' | 'denied' | 'unsupported' | 'far';

/** Within this distance of a turn, the next instruction is shown. */
const STEP_REACHED_M = 25;
/** Within this distance of the stop, you've arrived. */
const ARRIVED_M = 40;
/** Further than this from the route line, directions are fetched again from where you are. */
const OFF_ROUTE_M = 70;
/** GPS further than this from the stop is ignored (you're probably not on the trip yet). */
const GPS_MAX_KM = 150;

/**
 * Stop-to-stop navigation for one day: road directions to the next stop, the current turn, your live position
 * when the browser allows it, and Next/Previous to move along the day. Uses the free OSRM servers through the
 * backend, so there is no cost.
 */
@Component({
  selector: 'app-nav-panel',
  imports: [IconComponent],
  template: `
    @let t = target();
    <div class="nav" role="region" aria-label="Navigation">
      <header>
        <span class="tag" [style.background]="color()">Day {{ day().dayNumber }}</span>
        <span class="muted small grow">Stop {{ index() + 1 }} of {{ day().stops.length }}</span>
        <button class="icon-btn" [class.on]="voice()" (click)="toggleVoice()" [attr.aria-pressed]="voice()"
          [title]="voice() ? 'Turn spoken directions off' : 'Read directions out loud'">{{ voice() ? '🔊' : '🔈' }}</button>
        <button class="icon-btn" (click)="close.emit()" aria-label="Stop navigating" title="Stop navigating"><app-icon name="close" /></button>
      </header>

      @if (t) {
        <div class="to">
          <span class="num" [style.background]="catColor(t)">{{ index() + 1 }}</span>
          <div class="grow">
            <small class="muted">Heading to</small>
            <b class="name">{{ t.name }}</b>
            @if (dirs()) {
              <small class="eta">{{ distLabel(remainingM()) }} · {{ minutes(remainingMin()) }} · arrive about {{ etaClock() }}</small>
            }
          </div>
        </div>

        @if (arrived()) {
          <div class="now arrived">
            <span class="arrow">⚑</span>
            <div class="grow"><b>You've arrived at {{ t.name }}</b>
              <small class="muted">Enjoy it. Tap Next stop when you're ready to move on.</small></div>
          </div>
        } @else if (loading() && !dirs()) {
          <div class="now"><span class="spinner"></span><b>Getting directions…</b></div>
        } @else if (error(); as e) {
          <p class="soft-note">{{ e }}</p>
        } @else if (step(); as s) {
          <div class="now">
            <span class="arrow">{{ arrow(s) }}</span>
            <div class="grow">
              <b>{{ s.instruction }}</b>
              <small class="muted">{{ stepDistLabel() }}</small>
            </div>
          </div>
        }

        @if (dirs()?.source === 'estimate') {
          <p class="soft-note">The road-route service didn't answer, so this is a straight line. Open it in Google Maps for road directions.</p>
        }

        <div class="from small">
          <span class="gps" [class]="'gps ' + gps()"></span>
          <span class="muted">From {{ originLabel() }}</span>
        </div>

        <div class="controls">
          <button class="btn btn-sm" [disabled]="index() === 0" (click)="go(-1)" aria-label="Previous stop"><app-icon name="back" /></button>
          <div class="modes" role="group" aria-label="Travel mode">
            <button class="chip" [class.on]="mode() === 'driving'" (click)="setMode('driving')" title="Driving">🚗 Drive</button>
            <button class="chip" [class.on]="mode() === 'walking'" (click)="setMode('walking')" title="Walking">🚶 Walk</button>
          </div>
          @if (index() < day().stops.length - 1) {
            <button class="btn btn-sm btn-primary next" (click)="go(1)">Next stop <app-icon name="arrow" /></button>
          } @else {
            <button class="btn btn-sm btn-primary next" (click)="close.emit()">Finish</button>
          }
        </div>

        <div class="links">
          @if (dirs()?.steps?.length) {
            <button class="link" (click)="showSteps.set(!showSteps())" [attr.aria-expanded]="showSteps()">
              {{ showSteps() ? 'Hide' : 'Show' }} all {{ dirs()!.steps.length }} steps
            </button>
          }
          @if (user() && !follow()) { <button class="link" (click)="follow.set(true)">Follow me</button> }
          <a class="link" [href]="googleUrl()" target="_blank" rel="noopener">Open in Google Maps ↗</a>
        </div>

        @if (showSteps() && dirs(); as d) {
          <ol class="steps">
            @for (s of d.steps; track $index; let i = $index) {
              <li [class.done]="i < stepIdx()" [class.cur]="i === stepIdx()">
                <button (click)="pickStep(i, s)">
                  <span class="arrow sm">{{ arrow(s) }}</span>
                  <span class="grow">{{ s.instruction }}</span>
                  @if (s.distanceMeters > 0) { <span class="muted small">{{ distLabel(s.distanceMeters) }}</span> }
                </button>
              </li>
            }
          </ol>
        }
      } @else {
        <p class="soft-note">This day has no stops yet.</p>
      }
    </div>
  `,
  styles: [`
    :host { display: block; min-height: 0; }
    .nav {
      max-height: 100%; overflow-y: auto; overscroll-behavior: contain; padding: 14px 16px 16px;
      background: rgba(7, 11, 26, .95); border: 1px solid var(--line-strong); border-radius: 20px; box-shadow: var(--shadow);
      backdrop-filter: blur(18px); animation: in .25s cubic-bezier(.22,.7,.2,1) both; display: flex; flex-direction: column; gap: 12px;
    }
    @keyframes in { from { opacity: 0; transform: translateY(10px); } }
    header { display: flex; align-items: center; gap: 10px; }
    .grow { flex: 1; min-width: 0; }
    .tag { color: #fff; font-weight: 700; font-size: 12px; padding: 4px 10px; border-radius: 999px; }
    .icon-btn { width: 34px; height: 34px; display: grid; place-items: center; border-radius: 10px; border: 1px solid var(--line); background: rgba(255,255,255,.04); color: var(--ink); cursor: pointer; font-size: 15px; }
    .icon-btn.on { border-color: var(--accent); background: rgba(93,240,168,.12); }
    .icon-btn app-icon, .btn app-icon { width: 16px; height: 16px; }
    .to { display: flex; gap: 12px; align-items: center; }
    .to .num { width: 34px; height: 34px; border-radius: 50%; display: grid; place-items: center; font-weight: 800; color: #fff; flex: none; box-shadow: 0 0 16px rgba(0,0,0,.4); }
    .to small { display: block; }
    .to .name { display: block; font-size: 17px; line-height: 1.25; overflow: hidden; text-overflow: ellipsis; }
    .eta { color: var(--accent); font-weight: 600; margin-top: 2px; }
    .now { display: flex; gap: 12px; align-items: center; padding: 12px 14px; border-radius: 16px;
      background: linear-gradient(135deg, rgba(93,240,168,.16), rgba(47,211,138,.06)); border: 1px solid rgba(93,240,168,.35); }
    .now b { display: block; font-size: 16px; line-height: 1.3; }
    .now small { display: block; margin-top: 2px; }
    .now.arrived { background: linear-gradient(135deg, rgba(255,210,122,.18), rgba(255,210,122,.05)); border-color: rgba(255,210,122,.4); }
    .arrow { width: 42px; height: 42px; flex: none; display: grid; place-items: center; font-size: 24px; border-radius: 12px; background: rgba(4,6,15,.6); color: var(--accent); }
    .arrow.sm { width: 28px; height: 28px; font-size: 16px; border-radius: 8px; }
    .from { display: flex; align-items: center; gap: 8px; }
    .gps { width: 9px; height: 9px; border-radius: 50%; background: var(--muted-2); flex: none; }
    .gps.on { background: #4dabf7; box-shadow: 0 0 8px #4dabf7; }
    .gps.waiting { background: var(--warning); }
    .controls { display: flex; align-items: center; gap: 8px; }
    .modes { display: flex; gap: 6px; flex: 1; justify-content: center; }
    .modes .chip { padding: 6px 10px; font-size: 13px; }
    .modes .chip.on { background: linear-gradient(180deg, var(--accent), var(--accent-2)); color: var(--accent-ink); }
    .next { white-space: nowrap; }
    .links { display: flex; flex-wrap: wrap; gap: 6px 16px; font-size: 13px; }
    .link { background: none; border: 0; padding: 0; color: var(--accent); cursor: pointer; font: inherit; text-decoration: none; }
    .link:hover { text-decoration: underline; }
    .steps { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
    .steps button { width: 100%; display: flex; align-items: center; gap: 10px; text-align: left; padding: 8px; border-radius: 10px;
      border: 1px solid transparent; background: rgba(255,255,255,.03); color: var(--ink); cursor: pointer; font: inherit; font-size: 13px; }
    .steps li.cur button { border-color: rgba(93,240,168,.5); background: rgba(93,240,168,.08); }
    .steps li.done button { opacity: .45; }
    .soft-note { margin: 0; font-size: 13px; color: #ffe3a6; background: rgba(255,210,122,.08); border: 1px solid rgba(255,210,122,.25); padding: 8px 12px; border-radius: 12px; }
    .now .spinner { margin: 0 6px; }
  `],
})
export class NavPanelComponent implements OnInit, OnDestroy {
  readonly trip = input.required<Trip>();
  readonly day = input.required<Day>();
  readonly start = input(0);
  readonly mapState = output<NavMapState | null>();
  readonly focusPoint = output<[number, number]>();
  readonly close = output<void>();

  private api = inject(ApiService);
  minutes = minutes;

  index = signal(0);
  mode = signal<'driving' | 'walking'>('driving');
  gps = signal<GpsState>('waiting');
  user = signal<{ lat: number; lon: number } | null>(null);
  dirs = signal<Directions | null>(null);
  loading = signal(false);
  error = signal<string | null>(null);
  stepIdx = signal(0);
  showSteps = signal(false);
  /** Spoken directions are on by default; the speaker button mutes them. */
  voice = signal(true);
  follow = signal(true);

  private watchId: number | null = null;
  private sub?: Subscription;
  private routeKey = '';
  private lastFetchAt = 0;
  private lastSpoken = '';

  target = computed<Place | null>(() => this.day().stops[this.index()]?.place ?? null);
  /** Where the leg starts when there's no GPS: the previous stop, or your stay for the first stop. */
  previous = computed<Place | null>(() => this.index() === 0 ? this.trip().accommodation : this.day().stops[this.index() - 1]?.place ?? null);
  usingGps = computed(() => this.gps() === 'on' && !!this.user());
  originLabel = computed(() => {
    if (this.usingGps()) return 'your location';
    const p = this.previous();
    const why = this.gps() === 'denied' ? ' (location is off)' : this.gps() === 'far' ? " (you're far from this stop)" : '';
    return (p ? p.name : 'the map') + why;
  });
  step = computed<DirectionStep | null>(() => this.dirs()?.steps[this.stepIdx()] ?? null);
  color = computed(() => DAY_COLORS[(this.day().dayNumber - 1) % DAY_COLORS.length]);

  distToTarget = computed(() => {
    const u = this.user(), t = this.target();
    return this.usingGps() && u && t ? haversine(u.lat, u.lon, t.lat, t.lon) : null;
  });
  arrived = computed(() => { const d = this.distToTarget(); return d != null && d < ARRIVED_M; });
  distToStep = computed(() => {
    const u = this.user(), s = this.step();
    return this.usingGps() && u && s ? haversine(u.lat, u.lon, s.location[1], s.location[0]) : null;
  });
  remainingM = computed(() => {
    const d = this.dirs();
    if (!d) return 0;
    const ahead = d.steps.slice(this.stepIdx()).reduce((a, s) => a + s.distanceMeters, 0);
    const toStep = this.distToStep();
    return toStep != null ? toStep + ahead : d.distanceMeters;
  });
  remainingMin = computed(() => {
    const d = this.dirs();
    if (!d || d.distanceMeters <= 0) return 0;
    return Math.max(1, Math.round(d.durationSeconds / 60 * Math.min(1, this.remainingM() / d.distanceMeters)));
  });
  etaClock = computed(() => {
    const at = new Date(Date.now() + this.remainingMin() * 60_000);
    return at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  });
  stepDistLabel = computed(() => {
    const d = this.distToStep();
    if (d != null) return 'In ' + this.distLabel(d);
    const prev = this.dirs()?.steps[this.stepIdx() - 1];
    return prev ? 'After ' + this.distLabel(prev.distanceMeters) : 'Start here';
  });
  googleUrl = computed(() => {
    const t = this.target();
    if (!t) return 'https://www.google.com/maps';
    const p = new URLSearchParams({ api: '1', destination: `${t.lat},${t.lon}`, travelmode: this.mode() });
    const from = this.previous();
    if (!this.usingGps() && from) p.set('origin', `${from.lat},${from.lon}`);
    return 'https://www.google.com/maps/dir/?' + p.toString();
  });

  constructor() {
    // Tell the map what to draw.
    effect(() => {
      const t = this.target();
      const d = this.dirs();
      const u = this.user();
      const gpsOn = this.usingGps();
      if (!t) { untracked(() => this.mapState.emit(null)); return; }
      const state: NavMapState = {
        key: this.routeKey + ':' + (d ? 'r' : '-'),
        geometry: d?.geometry ?? [],
        estimate: d?.source === 'estimate',
        user: gpsOn && u ? [u.lon, u.lat] : null,
        target: [t.lon, t.lat],
        follow: gpsOn && this.follow(),
      };
      untracked(() => this.mapState.emit(state));
    });
    // Read each new instruction out loud when voice is on.
    effect(() => {
      const s = this.step();
      const arrived = this.arrived();
      const on = this.voice();
      if (!on) return;
      const name = this.target()?.name ?? 'your stop';
      const key = arrived ? 'arrived:' + name : s ? this.routeKey + ':' + this.stepIdx() + ':' + s.instruction : '';
      if (!key || key === this.lastSpoken) return;
      const first = !this.lastSpoken.startsWith(this.routeKey + ':');
      this.lastSpoken = key;
      if (arrived) { speak(`You have arrived at ${name}.`); return; }
      const d = untracked(() => this.distToStep());
      const lead = d != null && d > 60 ? `In ${spokenDistance(d)}, ` : '';
      const text = s!.type === 'arrive' ? `${name} is ahead.` : lead + lowerFirst(s!.instruction, !!lead) + '.';
      speak(first ? `Heading to ${name}. ${text}` : text);
    });
  }

  ngOnInit(): void {
    this.index.set(Math.max(0, Math.min(this.start(), this.day().stops.length - 1)));
    this.mode.set(this.trip().transport === 'WALKING' ? 'walking' : 'driving');
    this.startGps();
    this.fetch();
  }

  ngOnDestroy(): void {
    if (this.watchId != null) navigator.geolocation.clearWatch(this.watchId);
    this.sub?.unsubscribe();
    if (typeof speechSynthesis !== 'undefined') speechSynthesis.cancel();
    this.mapState.emit(null);
  }

  go(delta: number): void {
    const next = this.index() + delta;
    if (next < 0 || next >= this.day().stops.length) return;
    this.index.set(next);
    this.follow.set(true);
    this.fetch(true);
  }

  setMode(m: 'driving' | 'walking'): void {
    if (m === this.mode()) return;
    this.mode.set(m);
    this.fetch(true);
  }

  toggleVoice(): void {
    this.voice.update(v => !v);
    this.lastSpoken = this.voice() ? '' : this.lastSpoken;
    if (!this.voice() && typeof speechSynthesis !== 'undefined') speechSynthesis.cancel();
  }

  pickStep(i: number, s: DirectionStep): void {
    if (!this.usingGps()) this.stepIdx.set(i);
    this.follow.set(false);
    this.focusPoint.emit(s.location);
  }

  arrow(s: DirectionStep): string {
    if (s.type === 'arrive') return '⚑';
    if (s.type === 'depart') return '➤';
    if (s.type === 'roundabout' || s.type === 'rotary' || s.type === 'exit roundabout' || s.type === 'exit rotary') return '⟳';
    switch (s.modifier) {
      case 'left': return '↰';
      case 'right': return '↱';
      case 'slight left': return '↖';
      case 'slight right': return '↗';
      case 'sharp left': return '⤺';
      case 'sharp right': return '⤻';
      case 'uturn': return '⤸';
      default: return '↑';
    }
  }

  distLabel(m: number): string {
    if (m < 1000) return `${Math.max(10, Math.round(m / 10) * 10)} m`;
    return `${(m / 1000).toFixed(m < 10_000 ? 1 : 0)} km`;
  }

  catColor(p: Place): string {
    return categoryMeta(p.category).color;
  }

  // ------------------------------------------------------------------ GPS

  private startGps(): void {
    if (typeof navigator === 'undefined' || !navigator.geolocation || !window.isSecureContext) {
      this.gps.set('unsupported');
      return;
    }
    this.watchId = navigator.geolocation.watchPosition(
      pos => this.onPosition(pos.coords.latitude, pos.coords.longitude),
      err => {
        if (err.code === err.PERMISSION_DENIED) {
          this.gps.set('denied');
          this.user.set(null);
          this.fetch(true);
        }
      },
      { enableHighAccuracy: true, maximumAge: 5000, timeout: 20000 },
    );
  }

  private onPosition(lat: number, lon: number): void {
    const t = this.target();
    const wasGps = this.usingGps();
    this.user.set({ lat, lon });
    // Far from the stop (e.g. planning at home): keep directions from the previous stop instead.
    if (t && haversine(lat, lon, t.lat, t.lon) > GPS_MAX_KM * 1000) {
      this.gps.set('far');
      if (wasGps) this.fetch(true);
      return;
    }
    this.gps.set('on');
    if (!wasGps) { this.fetch(true); return; }
    this.advanceSteps(lat, lon);
    // Off the route? Get new directions from here, at most every 15 seconds.
    const d = this.dirs();
    if (d && d.source === 'osrm' && distanceToLine(lat, lon, d.geometry) > OFF_ROUTE_M && Date.now() - this.lastFetchAt > 15_000) {
      this.fetch(true);
    }
  }

  private advanceSteps(lat: number, lon: number): void {
    const d = this.dirs();
    if (!d) return;
    for (let j = d.steps.length - 1; j >= this.stepIdx(); j--) {
      const s = d.steps[j];
      if (haversine(lat, lon, s.location[1], s.location[0]) < STEP_REACHED_M) {
        this.stepIdx.set(Math.min(j + 1, d.steps.length - 1));
        return;
      }
    }
  }

  // ------------------------------------------------------------------ directions

  private fetch(force = false): void {
    const t = this.target();
    if (!t) return;
    const u = this.user();
    const from = this.usingGps() && u ? u : this.previous();
    const key = `${this.index()}:${this.mode()}:${this.usingGps() ? 'gps' : 'stop'}`;
    if (!force && key === this.routeKey && this.dirs()) return;
    this.sub?.unsubscribe();
    this.routeKey = key;
    this.error.set(null);
    this.stepIdx.set(0);
    if (!from) {
      this.dirs.set(null);
      this.loading.set(false);
      if (this.gps() === 'waiting') {
        this.error.set('Finding your location… Allow location access to get directions to your first stop.');
      } else {
        this.error.set('Turn on location, or set where you are staying, to get directions to the first stop.');
      }
      return;
    }
    if (haversine(from.lat, from.lon, t.lat, t.lon) < 15) {
      this.dirs.set({ distanceMeters: 0, durationSeconds: 0, geometry: [], source: 'osrm',
        steps: [{ instruction: 'You are already here', type: 'arrive', modifier: '', road: '', distanceMeters: 0, durationSeconds: 0, location: [t.lon, t.lat] }] });
      return;
    }
    this.loading.set(true);
    this.lastFetchAt = Date.now();
    this.sub = this.api.directions(from, { lat: t.lat, lon: t.lon }, this.mode()).subscribe({
      next: d => {
        this.dirs.set(d);
        this.loading.set(false);
        const u2 = this.user();
        if (this.usingGps() && u2) this.advanceSteps(u2.lat, u2.lon);
      },
      error: () => {
        this.loading.set(false);
        this.dirs.set(null);
        this.error.set("Couldn't get directions right now. Try again in a moment, or open it in Google Maps.");
      },
    });
  }
}

function haversine(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const r = 6_371_000, toRad = Math.PI / 180;
  const dLat = (lat2 - lat1) * toRad, dLon = (lon2 - lon1) * toRad;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * toRad) * Math.cos(lat2 * toRad) * Math.sin(dLon / 2) ** 2;
  return 2 * r * Math.asin(Math.sqrt(a));
}

/** Shortest distance in metres from a point to a [lon, lat] line, using a flat approximation (fine at city scale). */
export function distanceToLine(lat: number, lon: number, line: [number, number][]): number {
  if (!line.length) return Infinity;
  const kx = Math.cos(lat * Math.PI / 180) * 111_320, ky = 110_540;
  let best = Infinity;
  for (let i = 0; i < line.length; i++) {
    const ax = (line[i][0] - lon) * kx, ay = (line[i][1] - lat) * ky;
    if (i === line.length - 1) { best = Math.min(best, Math.hypot(ax, ay)); break; }
    const bx = (line[i + 1][0] - lon) * kx, by = (line[i + 1][1] - lat) * ky;
    const dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
    const t = len ? Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len)) : 0;
    best = Math.min(best, Math.hypot(ax + t * dx, ay + t * dy));
  }
  return best;
}

function spokenDistance(m: number): string {
  if (m < 1000) return `${Math.round(m / 50) * 50 || 50} metres`;
  const km = Math.round(m / 100) / 10;
  return `${km} kilometres`;
}

function lowerFirst(text: string, lower: boolean): string {
  return lower ? text.charAt(0).toLowerCase() + text.slice(1) : text;
}

function speak(text: string): void {
  if (typeof speechSynthesis === 'undefined') return;
  speechSynthesis.cancel();
  const u = new SpeechSynthesisUtterance(text);
  u.lang = 'en';
  speechSynthesis.speak(u);
}
