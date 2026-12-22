import { Component, OnInit, computed, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Day, Place, Stop, Trip } from '../core/models';
import { categoryMeta, costBadge, minutes, money } from '../utils/format';
import { IconComponent } from './icon';

/** Details for the place picked on the map or in the list, with the actions that fit it. */
@Component({
  selector: 'app-place-card',
  imports: [FormsModule, IconComponent],
  template: `
    @let p = place();
    <div class="pc">
      <button class="close" (click)="close.emit()" aria-label="Close"><app-icon name="close" /></button>
      @if (p.imageUrl) { <img class="photo" [src]="p.imageUrl" [alt]="p.name" loading="lazy" referrerpolicy="no-referrer" (error)="hideImg($event)" /> }
      <div class="pad">
        <div class="cat" [style.color]="meta().color">{{ meta().icon }} {{ meta().label }}@if (p.cuisine) { · {{ p.cuisine }} }@if (p.indoor) { · indoor }</div>
        <h3>{{ p.name }}</h3>
        @if (p.description) { <p class="small desc">{{ p.description }}</p> }

        <div class="facts">
          <div><app-icon name="wallet" />
            @if (cost(); as c) {
              <span><b>{{ c.amount ? money(c.amount, trip().currency) + ' per person' : 'Free' }}</b>
                <em class="badge" [class]="'badge ' + badge(c.source).cls">{{ badge(c.source).text }}</em><br />
                <small class="muted">{{ c.label }}</small></span>
            } @else { <span class="muted">No price information</span> }
          </div>
          <div><app-icon name="calendar" /><span>{{ p.openingHours || 'Opening hours not listed' }}</span></div>
          @if (p.address) { <div><app-icon name="pin" /><span>{{ p.address }}</span></div> }
          @if (p.phone) { <div><app-icon name="chat" /><a [href]="'tel:' + p.phone">{{ p.phone }}</a></div> }
          @if (p.website) { <div><app-icon name="globe" /><a [href]="p.website" target="_blank" rel="noopener">Website</a></div> }
          @if (nearest().length) {
            <div><app-icon name="route" /><span>@for (n of nearest(); track n.name) { {{ n.name }}: {{ n.km }} km<br /> }</span></div>
          }
          <div class="muted small"><app-icon name="sparkle" /><span>Ratings aren't available from OpenStreetMap.</span></div>
        </div>

        @if (stop(); as s) {
          <div class="edit">
            <label class="field">Your price per person <small>Overrides the estimate</small>
              <div class="row"><input type="number" min="0" [(ngModel)]="price" name="price" [placeholder]="s.cost.amountPerPerson ?? ''" />
                <button class="btn btn-sm" [disabled]="busy() || price == null" (click)="setPrice.emit({ stop: s, price: price! })">Save</button>
                @if (s.cost.source === 'USER') { <button class="btn btn-sm btn-ghost" [disabled]="busy()" (click)="clearPrice.emit(s)">Use estimate</button> }
              </div>
            </label>
            <label class="field">Time here
              <div class="row"><input type="number" min="10" max="600" step="15" [(ngModel)]="visit" name="visit" [placeholder]="s.visitMinutes" />
                <span class="muted small">min</span>
                <button class="btn btn-sm" [disabled]="busy() || !visit" (click)="setVisit.emit({ stop: s, minutes: visit! })">Save</button></div>
            </label>
            <label class="field">Notes
              <div class="row"><input [(ngModel)]="notes" name="notes" maxlength="1000" [placeholder]="s.notes || 'e.g. book tickets online'" />
                <button class="btn btn-sm" [disabled]="busy()" (click)="setNotes.emit({ stop: s, notes: notes })">Save</button></div>
            </label>
          </div>
        }

        <div class="actions">
          @if (stop(); as st) {
            <button class="btn btn-sm btn-primary" (click)="navigate.emit(st)" title="Turn-by-turn directions with voice"><app-icon name="pin" /> Navigate here</button>
          }
          <a class="btn btn-sm" [class.btn-primary]="!stop()" [href]="p.directionsUrl" target="_blank" rel="noopener"><app-icon name="route" /> Directions</a>
          @if (p.osmUrl) { <a class="btn btn-sm" [href]="p.osmUrl" target="_blank" rel="noopener">OpenStreetMap</a> }
          <button class="btn btn-sm" (click)="toggleSave.emit(p)"><app-icon name="heart" /> {{ saved() ? 'Saved' : 'Save' }}</button>
          @if (stop(); as s) {
            <button class="btn btn-sm" [disabled]="busy()" (click)="alternatives.emit(s)"><app-icon name="wallet" /> Cheaper options</button>
            <button class="btn btn-sm btn-danger" [disabled]="busy()" (click)="remove.emit(s)">Remove</button>
          } @else if (p.category === 'ACCOMMODATION') {
            <button class="btn btn-sm btn-primary" [disabled]="busy() || trip().accommodation?.id === p.id" (click)="stay.emit(p)">Stay here</button>
          } @else if (!readonly()) {
            <div class="add row">
              <select [(ngModel)]="addDay" name="day">
                @for (d of trip().days; track d.id) { <option [ngValue]="d">Day {{ d.dayNumber }}</option> }
              </select>
              <button class="btn btn-sm btn-primary" [disabled]="busy() || !addDay" (click)="add.emit({ place: p, day: addDay! })">+ Add to trip</button>
            </div>
          }
        </div>
      </div>
    </div>
  `,
  styles: [`
    :host { display: block; min-height: 0; }
    .pc {
      position: relative; width: 100%; max-height: 100%; overflow-y: auto; overscroll-behavior: contain; padding: 0;
      background: rgba(7, 11, 26, .94); border: 1px solid var(--line-strong); border-radius: 20px; box-shadow: var(--shadow);
      backdrop-filter: blur(18px); animation: in .25s cubic-bezier(.22,.7,.2,1) both;
    }
    @keyframes in { from { opacity: 0; transform: translateY(10px); } }
    .close {
      position: sticky; float: right; top: 10px; margin: 10px 10px -46px 0; z-index: 2; width: 34px; height: 34px; border-radius: 50%;
      display: grid; place-items: center; cursor: pointer; color: var(--ink); background: rgba(4,6,15,.75); border: 1px solid var(--line-strong); font-size: 15px;
    }
    .close:hover { color: var(--accent); }
    .photo { width: 100%; height: 170px; object-fit: cover; display: block; border-radius: 20px 20px 0 0; -webkit-mask: linear-gradient(180deg, #000 70%, transparent); mask: linear-gradient(180deg, #000 70%, transparent); }
    .pad { padding: 16px 18px 18px; }
    .cat { font-size: 11.5px; font-weight: 700; text-transform: uppercase; letter-spacing: .1em; }
    h3 { margin: 6px 0 8px; padding-right: 36px; font-size: 21px; }
    .desc { color: var(--muted); line-height: 1.55; }
    .facts { display: flex; flex-direction: column; gap: 10px; font-size: 14px; margin: 14px 0; padding: 14px 0; border-top: 1px solid var(--line); border-bottom: 1px solid var(--line); }
    .facts > div { display: flex; gap: 10px; align-items: flex-start; }
    .facts > div > app-icon { color: var(--muted-2); font-size: 17px; margin-top: 1px; }
    .facts em { font-style: normal; margin-left: 6px; }
    .facts a { word-break: break-all; }
    .edit { display: flex; flex-direction: column; gap: 12px; margin-bottom: 14px; }
    .edit .field { font-size: 13px; }
    .edit input { padding: 8px 10px; font-size: 14px; }
    .edit .row { gap: 8px; }
    .actions { display: flex; flex-wrap: wrap; gap: 8px; }
    .add { width: 100%; }
    .add select { padding: 8px 34px 8px 12px; width: auto; font-size: 14px; }
    @media (max-width: 900px) {
      .pc { border-radius: 22px 22px 0 0; padding-bottom: env(safe-area-inset-bottom); }
      .photo { height: 140px; border-radius: 22px 22px 0 0; }
    }
  `],
})
export class PlaceCardComponent implements OnInit {
  readonly place = input.required<Place>();
  readonly stop = input<Stop | null>(null);
  readonly trip = input.required<Trip>();
  readonly saved = input(false);
  readonly busy = input(false);
  readonly readonly = input(false);
  readonly close = output<void>();
  readonly remove = output<Stop>();
  readonly alternatives = output<Stop>();
  readonly add = output<{ place: Place; day: Day }>();
  readonly stay = output<Place>();
  readonly toggleSave = output<Place>();
  readonly setPrice = output<{ stop: Stop; price: number }>();
  readonly clearPrice = output<Stop>();
  readonly setVisit = output<{ stop: Stop; minutes: number }>();
  readonly setNotes = output<{ stop: Stop; notes: string }>();
  readonly navigate = output<Stop>();

  money = money;
  minutes = minutes;
  badge = costBadge;
  price: number | null = null;
  visit: number | null = null;
  notes = '';
  addDay: Day | null = null;

  meta = computed(() => categoryMeta(this.place().category));

  cost = computed(() => {
    const s = this.stop();
    if (s) return { amount: s.cost.amountPerPerson ?? 0, source: s.cost.source, label: s.cost.label };
    return this.place().estimatedCost;
  });

  /** Straight-line distance to the nearest few stops in the trip. */
  nearest = computed(() => {
    const p = this.place();
    const out: { name: string; km: number }[] = [];
    for (const d of this.trip().days) {
      for (const s of d.stops) {
        if (s.place.id === p.id) continue;
        out.push({ name: s.place.name, km: Math.round(haversine(p.lat, p.lon, s.place.lat, s.place.lon) * 10) / 10 });
      }
    }
    return out.sort((a, b) => a.km - b.km).slice(0, 3);
  });

  ngOnInit(): void {
    this.addDay = this.trip().days[0] ?? null;
  }

  hideImg(ev: Event): void {
    (ev.target as HTMLElement).style.display = 'none';
  }
}

function haversine(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const r = (x: number) => (x * Math.PI) / 180;
  const a = Math.sin(r(lat2 - lat1) / 2) ** 2 + Math.cos(r(lat1)) * Math.cos(r(lat2)) * Math.sin(r(lon2 - lon1) / 2) ** 2;
  return 6371 * 2 * Math.asin(Math.sqrt(a));
}
