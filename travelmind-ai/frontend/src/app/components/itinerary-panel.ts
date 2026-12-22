import { CdkDrag, CdkDragDrop, CdkDragHandle, CdkDropList, CdkDropListGroup } from '@angular/cdk/drag-drop';
import { Component, input, output } from '@angular/core';
import { Day, Stop, Trip } from '../core/models';
import { DAY_COLORS, categoryMeta, costBadge, dateLabel, minutes, money } from '../utils/format';

export interface StopMove {
  stop: Stop;
  fromDay: Day;
  toDay: Day;
  toIndex: number;
}

@Component({
  selector: 'app-itinerary-panel',
  imports: [CdkDropListGroup, CdkDropList, CdkDrag, CdkDragHandle],
  template: `
    @let t = trip();
    @if (t.aiSummary) {
      <div class="summary">
        <p>{{ t.aiSummary }}</p>
        <small class="muted">Planned by {{ t.generatedBy }}</small>
      </div>
    }
    @if (t.accommodation) {
      <button class="stay" (click)="focus.emit(t.accommodation)">
        <span class="stay-icon">🛏</span>
        <span class="grow"><small class="muted">Staying at</small><br /><b>{{ t.accommodation.name }}</b></span>
        <span class="muted small">Each day starts here</span>
      </button>
    }
    <div cdkDropListGroup>
      @for (d of t.days; track d.id) {
        <section class="day" [class.dim]="selectedDay() != null && selectedDay() !== d.dayNumber">
          <header class="day-head">
            <button class="day-pill" [style.background]="color(d.dayNumber)" (click)="selectDay.emit(selectedDay() === d.dayNumber ? null : d.dayNumber)"
                    [title]="selectedDay() === d.dayNumber ? 'Show all days on the map' : 'Show only this day on the map'">
              Day {{ d.dayNumber }}
            </button>
            <div class="grow">
              <b>{{ d.theme || 'Day plan' }}</b>
              <div class="muted small">
                {{ d.date ? dateLabel(d.date) + ' · ' : '' }}{{ d.stops.length }} stops
                @if (d.route && d.route.distanceKm > 0) { · {{ d.route.distanceKm }} km, {{ minutes(d.route.durationMinutes) }} travel }
                @if (d.route?.source === 'estimate') { <span title="The routing service was unavailable; times are straight-line estimates">(estimated)</span> }
              </div>
            </div>
            <div class="day-actions">
              <button class="btn btn-sm btn-ghost nav-go" [disabled]="!d.stops.length" (click)="dayAction.emit({ action: 'navigate', day: d })" title="Navigate this day, stop to stop, with spoken directions" aria-label="Navigate day {{ d.dayNumber }}">▶</button>
              <button class="btn btn-sm btn-ghost" [disabled]="busy()" (click)="dayAction.emit({ action: 'optimise', day: d })" title="Reorder this day's stops to cut travel">⇅</button>
              <button class="btn btn-sm btn-ghost" [disabled]="busy()" (click)="dayAction.emit({ action: 'rain', day: d })" title="Swap outdoor stops for indoor ones">☔</button>
              <button class="btn btn-sm btn-ghost" [disabled]="busy()" (click)="dayAction.emit({ action: 'regenerate', day: d })" title="Make a new plan for just this day">↻</button>
            </div>
          </header>

          <ol class="stops" cdkDropList [cdkDropListData]="d" (cdkDropListDropped)="drop($event)">
            @for (s of d.stops; track s.id; let i = $index) {
              <li class="stop" cdkDrag [cdkDragData]="s" [class.selected]="s.place.id === selectedPlaceId()">
                @if (s.travelFromPrevious && s.travelFromPrevious.distanceKm > 0) {
                  <div class="leg">{{ minutes(s.travelFromPrevious.durationMinutes) }} · {{ s.travelFromPrevious.distanceKm }} km</div>
                }
                <div class="stop-row">
                  <span class="handle" cdkDragHandle title="Drag to reorder or move to another day" aria-label="Drag handle">⋮⋮</span>
                  <span class="num" [style.background]="meta(s.place.category).color">{{ i + 1 }}</span>
                  <button class="stop-main" (click)="focus.emit(s.place)">
                    <span class="time">{{ s.arrival }}</span>
                    <span class="name">{{ s.place.name }}</span>
                    <span class="muted small">{{ meta(s.place.category).icon }} {{ meta(s.place.category).label }} · {{ minutes(s.visitMinutes) }}</span>
                  </button>
                  <span class="cost">
                    <b>{{ s.cost.amountPerPerson ? money(s.cost.amountPerPerson, t.currency) : s.cost.amountPerPerson === 0 ? (s.cost.source === 'FREE' ? 'Free' : 'Usually free') : '—' }}</b>
                    @if (s.cost.source !== 'FREE') {
                      <em class="badge" [class]="'badge ' + badge(s).cls" [title]="s.cost.label">{{ badge(s).text }}</em>
                    }
                  </span>
                  <button class="btn btn-sm btn-ghost btn-icon" [disabled]="busy()" (click)="remove.emit(s)" title="Remove stop" aria-label="Remove stop">✕</button>
                </div>
                @if (s.reason) { <p class="reason">{{ s.reason }}</p> }
                @if (s.notes) { <p class="note">📝 {{ s.notes }}</p> }
              </li>
            } @empty {
              <li class="empty-day">Nothing planned. Drag a stop here, add one from the map, or use ↻ to plan this day.</li>
            }
          </ol>
        </section>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .summary {
      position: relative; border-radius: 14px; padding: 14px 16px; margin-bottom: 14px; font-size: 14px;
      background: radial-gradient(120% 140% at 0% 0%, rgba(93,240,168,.12), transparent 60%), rgba(255,255,255,.03); border: 1px solid rgba(93,240,168,.2);
    }
    .summary p { margin: 0 0 6px; line-height: 1.55; }
    .summary small { display: flex; align-items: center; gap: 6px; }
    .summary small::before { content: ''; width: 6px; height: 6px; border-radius: 50%; background: var(--accent); box-shadow: 0 0 8px var(--accent); }
    .stay {
      display: flex; gap: 12px; width: 100%; align-items: center; padding: 11px 13px; margin-bottom: 16px; cursor: pointer; text-align: left;
      font: inherit; color: var(--ink); background: rgba(255,255,255,.03); border: 1px solid var(--line); border-radius: 14px; transition: border-color .2s;
    }
    .stay:hover { border-color: rgba(93,240,168,.35); }
    .stay-icon { width: 34px; height: 34px; border-radius: 10px; display: grid; place-items: center; font-size: 17px; background: linear-gradient(180deg, var(--accent), var(--accent-2)); flex: none; }
    .day { margin-bottom: 20px; transition: opacity .25s; }
    .day.dim { opacity: .45; }
    .day-head { display: flex; gap: 10px; align-items: center; margin-bottom: 10px; }
    .day-head b { font-size: 14.5px; }
    .day-pill {
      border: 0; color: #fff; border-radius: 10px; padding: 7px 11px; cursor: pointer; font: inherit; font-size: 13px; font-weight: 700; flex: none;
      text-shadow: 0 1px 2px rgba(0,0,0,.3); box-shadow: 0 6px 18px -8px currentColor;
    }
    .day-actions { display: flex; }
    .day-actions .btn { padding: 6px 8px; color: var(--muted); }
    .day-actions .btn:hover:not(:disabled) { color: var(--accent); }
    .stops { list-style: none; margin: 0; padding: 0; min-height: 40px; display: flex; flex-direction: column; gap: 6px; }
    .stop {
      background: rgba(255,255,255,.035); border: 1px solid var(--line); border-radius: 14px; padding: 9px 10px;
      transition: border-color .2s, background .2s;
    }
    .stop:hover { border-color: var(--line-strong); }
    .stop.selected { border-color: rgba(93,240,168,.55); background: rgba(93,240,168,.06); box-shadow: 0 0 0 3px rgba(93,240,168,.1); }
    .stop-row { display: flex; gap: 8px; align-items: center; }
    .handle { cursor: grab; color: var(--muted-2); letter-spacing: -3px; user-select: none; padding: 0 2px; touch-action: none; }
    .num { width: 26px; height: 26px; border-radius: 50%; color: #fff; font-size: 12px; font-weight: 800; display: grid; place-items: center; flex: none; border: 2px solid rgba(4,6,15,.8); }
    .stop-main { flex: 1; min-width: 0; text-align: left; border: 0; background: none; cursor: pointer; font: inherit; color: var(--ink); display: flex; flex-direction: column; padding: 0; gap: 1px; }
    .time { font-size: 11.5px; color: var(--accent); font-weight: 600; letter-spacing: .02em; }
    .name { font-weight: 600; font-size: 14.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .cost { display: flex; flex-direction: column; align-items: flex-end; gap: 3px; font-size: 13.5px; }
    .cost em { font-style: normal; }
    .stop-row > .btn { color: var(--muted-2); }
    .stop-row > .btn:hover:not(:disabled) { color: var(--danger); }
    .leg { font-size: 11.5px; color: var(--muted-2); margin: -2px 0 7px 44px; }
    .leg::before { content: '↓ '; }
    .reason { margin: 6px 0 0 70px; font-size: 12.5px; color: var(--muted); line-height: 1.45; }
    .note { margin: 4px 0 0 70px; font-size: 12.5px; }
    .empty-day { border: 1px dashed var(--line-strong); border-radius: 14px; padding: 16px; color: var(--muted); font-size: 13px; text-align: center; }
    .cdk-drag-preview { box-shadow: var(--shadow); border-radius: 14px; background: #0c1226; border: 1px solid rgba(93,240,168,.4); color: var(--ink); }
    .cdk-drag-placeholder { opacity: .25; }
    .cdk-drop-list-dragging .stop:not(.cdk-drag-placeholder) { transition: transform 200ms; }
    @media (max-width: 480px) { .reason, .note { margin-left: 36px; } }
  `],
})
export class ItineraryPanelComponent {
  readonly trip = input.required<Trip>();
  readonly busy = input(false);
  readonly selectedDay = input<number | null>(null);
  readonly selectedPlaceId = input<number | null>(null);
  readonly selectDay = output<number | null>();
  readonly focus = output<Stop['place']>();
  readonly remove = output<Stop>();
  readonly reorder = output<{ day: Day; stopIds: number[] }>();
  readonly move = output<StopMove>();
  readonly dayAction = output<{ action: 'optimise' | 'rain' | 'regenerate' | 'navigate'; day: Day }>();

  meta = categoryMeta;
  money = money;
  minutes = minutes;
  dateLabel = dateLabel;

  color(dayNumber: number): string {
    return DAY_COLORS[(dayNumber - 1) % DAY_COLORS.length];
  }

  badge(s: Stop) {
    return costBadge(s.cost.source);
  }

  drop(event: CdkDragDrop<Day, Day, Stop>): void {
    const from = event.previousContainer.data;
    const to = event.container.data;
    if (from === to) {
      if (event.previousIndex === event.currentIndex) return;
      const ids = from.stops.map(s => s.id);
      const [moved] = ids.splice(event.previousIndex, 1);
      ids.splice(event.currentIndex, 0, moved);
      this.reorder.emit({ day: from, stopIds: ids });
    } else {
      this.move.emit({ stop: event.item.data, fromDay: from, toDay: to, toIndex: event.currentIndex });
    }
  }
}
