import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Subject, debounceTime, distinctUntilChanged, filter, switchMap, catchError, of } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { GeocodeResult } from '../../core/models';
import { ToastService, errorMessage } from '../../core/toast.service';
import { IconComponent } from '../../components/icon';
import { money } from '../../utils/format';

const INTEREST_ICONS: Record<string, string> = {
  sightseeing: '📸', culture: '🏛', nature: '🌿', beaches: '🏖', food: '🍽', nightlife: '🍸', shopping: '🛍',
  adventure: '🧗', family: '👨‍👩‍👧',
};

@Component({
  selector: 'app-new-trip',
  imports: [FormsModule, IconComponent],
  template: `
    <div class="page narrow">
      <header class="intro rise">
        <span class="eyebrow">New trip</span>
        <h1>Where are we going?</h1>
        <p class="muted">Fill in the basics. You can change everything later, right on the map.</p>
      </header>

      <form class="form glass-strong rise" style="--rd:80ms" (ngSubmit)="submit()" #f="ngForm">
        <section>
          <h2><span class="n">1</span> Destination and dates</h2>
          <label class="field dest">Where to?
            <div class="input-icon"><app-icon name="pin" />
              <input name="destination" [(ngModel)]="destination" (ngModelChange)="onDestination($event)" required
                     placeholder="e.g. Cape Town" autocomplete="off" />
            </div>
            @if (suggestions().length && !picked()) {
              <div class="suggest">
                @for (s of suggestions(); track s.displayName) {
                  <button type="button" (click)="pick(s)"><b>{{ s.name }}</b><small>{{ s.displayName }}</small></button>
                }
              </div>
            }
            @if (picked()) { <small class="picked"><app-icon name="globe" /> {{ picked()!.displayName }}</small> }
          </label>
          <div class="grid-2">
            <label class="field">Start date <small>Optional, needed for the weather forecast</small>
              <input name="startDate" type="date" [(ngModel)]="startDate" [min]="today" />
            </label>
            <label class="field">Number of days <small>Up to 14</small>
              <input name="days" type="number" [(ngModel)]="durationDays" min="1" max="14" required />
            </label>
          </div>
        </section>

        <section>
          <h2><span class="n">2</span> Budget</h2>
          <div class="grid-2">
            <label class="field">Total budget <small>For the whole group: stay, food, activities and transport</small>
              <div class="input-icon money"><span class="sym">{{ symbol() }}</span>
                <input name="budget" type="number" [(ngModel)]="totalBudget" min="1" required />
              </div>
            </label>
            <label class="field">Currency <small>Prices are shown in this currency</small>
              <select name="currency" [(ngModel)]="currency">
                @for (c of currencies(); track c) { <option [value]="c">{{ currencyName(c) }}</option> }
              </select>
            </label>
          </div>
          <div class="grid-2">
            <label class="field">Group size
              <input name="group" type="number" [(ngModel)]="groupSize" min="1" max="20" />
            </label>
            <label class="field">Travel style
              <select name="style" [(ngModel)]="travelStyle">
                <option value="BUDGET">Budget</option><option value="MODERATE">Moderate</option><option value="LUXURY">Luxury</option>
              </select>
            </label>
          </div>
          <label class="check"><input name="stay" type="checkbox" [(ngModel)]="includeAccommodation" /> Recommend a place to stay and include it in the budget</label>
        </section>

        <section>
          <h2><span class="n">3</span> Your style</h2>
          <div class="field">What do you enjoy?
            <div class="chips">
              @for (i of interests(); track i) {
                <button type="button" class="chip" [class.on]="chosen().has(i)" (click)="toggle(i)">{{ icon(i) }} {{ i }}</button>
              }
            </div>
          </div>
          <div class="grid-2">
            <label class="field">Pace
              <select name="pace" [(ngModel)]="pace">
                <option value="RELAXED">Relaxed (2 a day)</option><option value="BALANCED">Balanced (3 a day)</option><option value="PACKED">Packed (4 a day)</option>
              </select>
            </label>
            <label class="field">Getting around
              <select name="transport" [(ngModel)]="transport">
                <option value="DRIVING">Car</option><option value="PUBLIC">Public transport</option><option value="WALKING">Walking</option>
              </select>
            </label>
          </div>
        </section>

        @if (error()) { <p class="error-text">{{ error() }}</p> }
        <button class="btn btn-primary big" type="submit" [disabled]="busy() || f.invalid">
          @if (busy()) { <span class="spinner"></span> {{ step() }} } @else { <app-icon name="sparkle" /> Build my itinerary }
        </button>
      </form>
    </div>
  `,
  styles: [`
    .narrow { max-width: 780px; }
    .intro { margin-bottom: 26px; }
    .intro h1 { font-size: clamp(30px, 4.5vw, 44px); margin: 0 0 10px; }
    .intro p { margin: 0; }
    .form { display: flex; flex-direction: column; gap: 8px; padding: 30px; border-radius: var(--radius-lg); }
    section { display: flex; flex-direction: column; gap: 18px; padding: 8px 0 26px; border-bottom: 1px solid var(--line); }
    section:last-of-type { border-bottom: 0; }
    h2 { display: flex; align-items: center; gap: 12px; font-size: 18px; margin: 10px 0 2px; }
    .n { width: 28px; height: 28px; border-radius: 50%; display: grid; place-items: center; font-size: 13px; color: var(--accent); background: rgba(93,240,168,.1); border: 1px solid rgba(93,240,168,.3); }
    .dest { position: relative; }
    .input-icon { position: relative; display: flex; align-items: center; }
    .input-icon > app-icon, .input-icon .sym { position: absolute; left: 14px; color: var(--muted); font-size: 17px; pointer-events: none; }
    .input-icon .sym { font-size: 15px; font-weight: 600; }
    .input-icon input { padding-left: 42px; }
    .suggest {
      position: absolute; top: 76px; left: 0; right: 0; z-index: 5; padding: 6px; display: flex; flex-direction: column;
      background: var(--glass-solid); border: 1px solid var(--line-strong); border-radius: 14px; box-shadow: var(--shadow);
    }
    .suggest button { text-align: left; border: 0; background: none; padding: 9px 12px; border-radius: 10px; cursor: pointer; display: flex; flex-direction: column; font: inherit; color: var(--ink); }
    .suggest button:hover { background: rgba(255,255,255,.06); }
    .suggest small { color: var(--muted); font-weight: 400; }
    .picked { display: flex; align-items: center; gap: 6px; color: var(--accent) !important; }
    .check { display: flex; gap: 10px; align-items: center; font-size: .92rem; color: var(--muted); cursor: pointer; }
    .chips .chip { text-transform: capitalize; }
    .big { padding: 15px; font-size: 16px; margin-top: 10px; }
    @media (max-width: 560px) { .form { padding: 22px 18px; } }
  `],
})
export class NewTripPage implements OnInit {
  private api = inject(ApiService);
  private auth = inject(AuthService);
  private router = inject(Router);
  private toast = inject(ToastService);
  private search$ = new Subject<string>();

  today = new Date().toISOString().slice(0, 10);
  destination = '';
  startDate = '';
  durationDays = 3;
  totalBudget = 12000;
  currency = this.auth.user()?.preferredCurrency ?? 'ZAR';
  travelStyle = this.auth.user()?.travelStyle ?? 'MODERATE';
  pace = 'BALANCED';
  transport = 'DRIVING';
  groupSize = 2;
  includeAccommodation = true;

  currencies = signal<string[]>(['ZAR', 'USD', 'EUR', 'GBP']);
  interests = signal<string[]>(Object.keys(INTEREST_ICONS));
  chosen = signal(new Set<string>(this.auth.user()?.favouriteInterests?.length ? this.auth.user()!.favouriteInterests : ['sightseeing', 'food']));
  suggestions = signal<GeocodeResult[]>([]);
  picked = signal<GeocodeResult | null>(null);
  busy = signal(false);
  step = signal('');
  error = signal<string | null>(null);
  hasChoice = computed(() => this.chosen().size > 0);

  ngOnInit(): void {
    this.api.meta().subscribe({ next: m => { this.currencies.set(m.currencies); this.interests.set(m.interests); }, error: () => undefined });
    this.search$.pipe(
      debounceTime(450),
      distinctUntilChanged(),
      filter(q => q.trim().length >= 3),
      switchMap(q => this.api.geocode(q).pipe(catchError(() => of([] as GeocodeResult[])))),
    ).subscribe(r => this.suggestions.set(r));
  }

  /** The currency symbol shown in the budget field, e.g. "R". */
  symbol(): string {
    return money(0, this.currency).replace(/[\d.,\s-]/g, '') || this.currency;
  }

  currencyName(c: string): string {
    const names: Record<string, string> = {
      ZAR: 'South African rand', USD: 'US dollar', EUR: 'Euro', GBP: 'British pound', AUD: 'Australian dollar', CAD: 'Canadian dollar',
      NAD: 'Namibian dollar', BWP: 'Botswana pula', KES: 'Kenyan shilling', NGN: 'Nigerian naira', AED: 'UAE dirham',
    };
    return names[c] ? `${c} · ${names[c]}` : c;
  }

  icon(i: string): string {
    return INTEREST_ICONS[i] ?? '•';
  }

  onDestination(q: string): void {
    this.picked.set(null);
    this.search$.next(q);
  }

  pick(s: GeocodeResult): void {
    this.picked.set(s);
    this.destination = s.displayName.split(',').slice(0, 2).join(',').trim();
    this.suggestions.set([]);
  }

  toggle(i: string): void {
    this.chosen.update(set => {
      const next = new Set(set);
      next.has(i) ? next.delete(i) : next.add(i);
      return next;
    });
  }

  submit(): void {
    this.busy.set(true);
    this.error.set(null);
    this.step.set('Saving your trip…');
    const p = this.picked();
    this.api.createTrip({
      destination: this.destination,
      lat: p?.lat, lon: p?.lon,
      startDate: this.startDate || null,
      durationDays: this.durationDays,
      totalBudget: this.totalBudget,
      currency: this.currency,
      interests: [...this.chosen()],
      travelStyle: this.travelStyle,
      transport: this.transport,
      pace: this.pace,
      groupSize: this.groupSize,
      includeAccommodation: this.includeAccommodation,
    }).subscribe({
      next: trip => {
        this.step.set('Finding places and building your itinerary…');
        this.api.generate(trip.id!).subscribe({
          next: r => { this.toast.success(r.message); this.router.navigate(['/trips', trip.id]); },
          error: e => {
            // The trip is saved as a draft; open it so the traveller can retry.
            this.toast.error(e, 'The trip was saved, but the itinerary could not be built yet.');
            this.router.navigate(['/trips', trip.id]);
          },
        });
      },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }
}
