import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { Trip } from '../../core/models';
import { ToastService, errorMessage } from '../../core/toast.service';
import { ItineraryPanelComponent } from '../../components/itinerary-panel';
import { MapSelection, TripMapComponent } from '../../components/trip-map';
import { PlaceCardComponent } from '../../components/place-card';
import { dateLabel, money, plural } from '../../utils/format';
import { IconComponent } from '../../components/icon';
import { exportTripPdf } from '../../utils/pdf-export';

/** Read-only view of a trip someone shared with a link. */
@Component({
  selector: 'app-shared',
  imports: [FormsModule, RouterLink, TripMapComponent, ItineraryPanelComponent, PlaceCardComponent, IconComponent],
  template: `
    @if (error()) {
      <div class="page empty"><h2>This trip isn't available</h2><p>{{ error() }}</p><a routerLink="/" class="btn btn-primary">Go to TravelMind</a></div>
    } @else if (trip(); as t) {
      <div class="ws">
        <aside class="side">
          <div class="head">
            <span class="eyebrow">Shared by {{ t.ownerName || 'a TravelMind traveller' }}</span>
            <h2>{{ t.title }}</h2>
            <p class="muted small">{{ t.destination }} · {{ t.startDate ? dateLabel(t.startDate) + ' – ' + dateLabel(t.endDate) : plural(t.durationDays, 'day') }}
              · Planned {{ money(t.budget.planned, t.currency) }} of {{ money(t.budget.totalBudget, t.currency) }}</p>
            <div class="row"><button class="btn btn-sm" (click)="pdf(t)"><app-icon name="download" /> PDF</button><a routerLink="/register" class="btn btn-sm btn-primary">Plan your own trip <app-icon name="arrow" /></a></div>
          </div>
          <div class="body">
            <app-itinerary-panel class="readonly" [trip]="t" [selectedDay]="day()" (selectDay)="day.set($event)" (focus)="focus($event)" />
            <details class="report">
              <summary class="muted small">Report this trip</summary>
              <form (ngSubmit)="report()" class="row">
                <input name="r" [(ngModel)]="reason" placeholder="What's wrong?" maxlength="500" required />
                <button class="btn btn-sm" [disabled]="!reason.trim() || reported()">{{ reported() ? 'Sent' : 'Send' }}</button>
              </form>
            </details>
          </div>
        </aside>
        <section class="map-area">
          <app-trip-map [trip]="t" [selectedDay]="day()" [selectedPlaceId]="sel()?.place?.id ?? null" (select)="sel.set($event)" />
          @if (sel(); as s) {
            <div class="card-slot"><app-place-card [place]="s.place" [stop]="null" [trip]="t" [readonly]="true" (close)="sel.set(null)" (toggleSave)="noop()" /></div>
          }
        </section>
      </div>
    } @else {
      <div class="empty"><span class="spinner"></span></div>
    }
  `,
  styles: [`
    :host { display: block; height: 100%; }
    .ws { position: relative; height: 100%; overflow: hidden; background: #060a18; }
    .map-area { position: absolute; inset: 0; }
    app-trip-map { position: absolute; inset: 0; }
    .side {
      position: absolute; z-index: 10; top: 14px; left: 14px; bottom: 14px; width: 410px; display: flex; flex-direction: column; min-height: 0; overflow: hidden;
      background: rgba(7, 11, 26, .86); border: 1px solid var(--line-strong); border-radius: 22px; box-shadow: var(--shadow); backdrop-filter: blur(20px);
    }
    .head { padding: 18px 18px 14px; border-bottom: 1px solid var(--line); display: flex; flex-direction: column; gap: 8px; }
    .head .eyebrow { margin: 0; }
    .head h2 { margin: 0; font-size: 20px; }
    .head p { margin: 0; line-height: 1.5; }
    .body { flex: 1; overflow: auto; padding: 14px 16px; }
    .card-slot { position: absolute; z-index: 9; top: 14px; right: 60px; bottom: 14px; width: 360px; pointer-events: none; display: flex; flex-direction: column; }
    .card-slot > * { pointer-events: auto; }
    /* Hide editing controls in the shared view. */
    .readonly ::ng-deep .day-actions, .readonly ::ng-deep .handle, .readonly ::ng-deep .stop-row > .btn { display: none; }
    .report { margin-top: 24px; }
    .report summary { cursor: pointer; }
    .report form { margin-top: 10px; }
    @media (max-width: 900px) {
      .side { top: auto; left: 0; right: 0; bottom: 0; width: auto; height: 50%; border-radius: 22px 22px 0 0; }
      .card-slot { top: auto; left: 0; right: 0; bottom: 0; width: auto; max-height: 78%; z-index: 20; }
    }
  `],
})
export class SharedPage implements OnInit {
  readonly token = input.required<string>();
  private api = inject(ApiService);
  private toast = inject(ToastService);
  trip = signal<Trip | null>(null);
  error = signal<string | null>(null);
  day = signal<number | null>(null);
  sel = signal<MapSelection | null>(null);
  reported = signal(false);
  reason = '';
  money = money;
  dateLabel = dateLabel;
  plural = plural;

  ngOnInit(): void {
    this.api.shared(this.token()).subscribe({
      next: t => this.trip.set(t),
      error: e => this.error.set(errorMessage(e, 'The link may have expired or been turned off.')),
    });
  }

  focus(place: Trip['days'][number]['stops'][number]['place']): void {
    this.sel.set({ place, stop: null, dayNumber: null });
  }

  pdf(t: Trip): void {
    exportTripPdf(t);
  }

  noop(): void {
    this.toast.show('Sign in to save places to your profile.');
  }

  report(): void {
    this.api.report(this.token(), this.reason.trim()).subscribe({
      next: () => { this.reported.set(true); this.toast.success('Thanks, an admin will take a look.'); },
      error: e => this.toast.error(e),
    });
  }
}
