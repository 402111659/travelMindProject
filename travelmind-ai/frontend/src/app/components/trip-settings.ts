import { Component, OnInit, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Trip, UpdatePreferences } from '../core/models';

const INTERESTS = ['sightseeing', 'culture', 'nature', 'beaches', 'food', 'nightlife', 'shopping', 'adventure', 'family'];

@Component({
  selector: 'app-trip-settings',
  imports: [FormsModule],
  template: `
    <div class="backdrop" (click)="close.emit()"></div>
    <form class="dialog wide" (ngSubmit)="save(false)" role="dialog" aria-label="Trip settings">
      <span class="eyebrow">Settings</span>
      <h2>Trip settings</h2>
      <label class="field">Title <input name="title" [(ngModel)]="f.title" maxlength="200" /></label>
      <div class="grid-2">
        <label class="field">Start date <input name="sd" type="date" [(ngModel)]="f.startDate" /></label>
        <label class="field">Days <input name="days" type="number" min="1" max="14" [(ngModel)]="f.durationDays" /></label>
        <label class="field">Total budget <input name="b" type="number" min="1" [(ngModel)]="f.totalBudget" /></label>
        <label class="field">Currency
          <select name="c" [(ngModel)]="f.currency">@for (c of currencies(); track c) { <option [value]="c">{{ c }}</option> }</select>
        </label>
        <label class="field">Style
          <select name="s" [(ngModel)]="f.travelStyle"><option value="BUDGET">Budget</option><option value="MODERATE">Moderate</option><option value="LUXURY">Luxury</option></select>
        </label>
        <label class="field">Pace
          <select name="p" [(ngModel)]="f.pace"><option value="RELAXED">Relaxed</option><option value="BALANCED">Balanced</option><option value="PACKED">Packed</option></select>
        </label>
        <label class="field">Getting around
          <select name="t" [(ngModel)]="f.transport"><option value="DRIVING">Car</option><option value="PUBLIC">Public transport</option><option value="WALKING">Walking</option></select>
        </label>
        <label class="field">Group size <input name="g" type="number" min="1" max="20" [(ngModel)]="f.groupSize" /></label>
      </div>
      <div class="field">Interests
        <div class="chips">@for (i of interests; track i) { <button type="button" class="chip" [class.on]="f.interests!.includes(i)" (click)="toggle(i)">{{ i }}</button> }</div>
      </div>
      <label class="check"><input type="checkbox" name="acc" [(ngModel)]="f.includeAccommodation" /> Include a place to stay</label>
      <div class="row end">
        <button type="button" class="btn" (click)="close.emit()">Cancel</button>
        <button type="submit" class="btn">Save</button>
        <button type="button" class="btn btn-primary" (click)="save(true)">Save and rebuild itinerary</button>
      </div>
    </form>
  `,
  styles: [`
    .wide { width: min(660px, 94vw); gap: 16px; }
    .eyebrow { margin-bottom: -6px; }
    h2 { margin: 0; font-size: 22px; }
    .check { display: flex; gap: 10px; align-items: center; color: var(--muted); cursor: pointer; }
    .end { justify-content: flex-end; flex-wrap: wrap; gap: 8px; padding-top: 6px; }
    .chip { text-transform: capitalize; }
    @media (max-width: 560px) { .end .btn { flex: 1; } }
  `],
})
export class TripSettingsComponent implements OnInit {
  readonly trip = input.required<Trip>();
  readonly currencies = input<string[]>(['ZAR', 'USD', 'EUR', 'GBP']);
  readonly close = output<void>();
  readonly saved = output<{ prefs: UpdatePreferences; rebuild: boolean }>();
  interests = INTERESTS;
  f: UpdatePreferences = {};

  ngOnInit(): void {
    const t = this.trip();
    this.f = {
      title: t.title, startDate: t.startDate, durationDays: t.durationDays, totalBudget: t.totalBudget, currency: t.currency,
      travelStyle: t.travelStyle, pace: t.pace, transport: t.transport, groupSize: t.groupSize, interests: [...t.interests],
      includeAccommodation: t.includeAccommodation,
    };
  }

  toggle(i: string): void {
    const list = this.f.interests ?? [];
    this.f.interests = list.includes(i) ? list.filter(x => x !== i) : [...list, i];
  }

  save(rebuild: boolean): void {
    const prefs = { ...this.f };
    if (!prefs.startDate) delete prefs.startDate;
    this.saved.emit({ prefs, rebuild });
  }
}
