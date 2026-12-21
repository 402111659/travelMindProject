import { Component, computed, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Trip } from '../core/models';
import { money, plural } from '../utils/format';
import { IconComponent } from './icon';

@Component({
  selector: 'app-budget-panel',
  imports: [FormsModule, IconComponent],
  template: `
    @let b = trip().budget;
    <div class="totals">
      <div><small class="muted">Budget</small><b>{{ money(b.totalBudget, b.currency) }}</b></div>
      <div><small class="muted">Planned</small><b>{{ money(b.planned, b.currency) }}</b></div>
      <div [class.over]="b.overBudget" [class.ok]="!b.overBudget"><small class="muted">{{ b.overBudget ? 'Over by' : 'Left' }}</small>
        <b>{{ money(b.overBudget ? -b.remaining : b.remaining, b.currency) }}</b></div>
    </div>

    <div class="bar" role="img" [attr.aria-label]="'Planned spend is ' + pct() + '% of the budget'">
      @for (s of segments(); track s.key) {
        <span [style.width.%]="s.pct" [style.background]="s.color" [title]="s.label + ': ' + money(s.value, b.currency)"></span>
      }
    </div>
    <div class="legend">
      @for (s of segments(); track s.key) {
        <div class="leg-row">
          <span class="sw" [style.background]="s.color"></span>
          <span class="grow">{{ s.label }}</span>
          <b>{{ money(s.value, b.currency) }}</b>
        </div>
      }
    </div>
    <p class="muted small">For {{ trip().groupSize }} {{ trip().groupSize === 1 ? 'person' : 'people' }} over {{ plural(trip().durationDays, 'day') }}.
      Food includes everyday meals as well as the restaurants in the plan. Stay, everyday meals and transport use typical
      {{ trip().travelStyle.toLowerCase() }} prices.</p>

    @for (w of b.warnings; track w) {
      <div class="warn" [class.danger]="b.overBudget && $first">{{ w }}</div>
    }

    <div class="actions">
      <button class="btn btn-sm" [disabled]="busy()" (click)="cheapen.emit()"><app-icon name="wallet" /> Swap the priciest stop</button>
      <button class="btn btn-sm" [disabled]="busy() || !b.overBudget" (click)="fit.emit()"><app-icon name="bolt" /> Fit the plan to my budget</button>
    </div>

    <form class="set-budget" (ngSubmit)="newBudget && setBudget.emit(newBudget)">
      <label class="field">Change the total budget
        <div class="row"><input type="number" name="b" [(ngModel)]="newBudget" min="1" /><button class="btn btn-sm" [disabled]="busy() || !newBudget">Update</button></div>
      </label>
    </form>
  `,
  styles: [`
    .totals { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin-bottom: 16px; }
    .totals div { background: rgba(255,255,255,.035); border: 1px solid var(--line); border-radius: 14px; padding: 11px 12px; display: flex; flex-direction: column; gap: 2px; min-width: 0; }
    .totals small { font-size: 11.5px; text-transform: uppercase; letter-spacing: .1em; }
    .totals b { font-size: 17px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .over { border-color: rgba(255,107,129,.35) !important; }
    .over b { color: var(--danger); }
    .ok b { color: var(--accent); }
    .bar { display: flex; height: 12px; border-radius: 99px; overflow: hidden; background: rgba(255,255,255,.06); margin-bottom: 14px; gap: 2px; }
    .bar span { box-shadow: 0 0 12px currentColor; }
    .legend { display: flex; flex-direction: column; gap: 8px; margin-bottom: 12px; font-size: 14px; }
    .leg-row { display: flex; align-items: center; gap: 10px; }
    .sw { width: 10px; height: 10px; border-radius: 50%; }
    p.small { line-height: 1.55; }
    .warn { display: flex; gap: 8px; background: rgba(255,210,122,.08); border: 1px solid rgba(255,210,122,.25); color: #ffe3a6; padding: 10px 12px; border-radius: 12px; font-size: 13px; margin-bottom: 8px; line-height: 1.45; }
    .warn.danger { background: rgba(255,107,129,.08); border-color: rgba(255,107,129,.35); color: #ffb3bf; }
    .actions { display: flex; flex-wrap: wrap; gap: 8px; margin: 14px 0 18px; }
    .set-budget { padding-top: 16px; border-top: 1px solid var(--line); }
    .set-budget input { flex: 1; }
  `],
})
export class BudgetPanelComponent {
  readonly trip = input.required<Trip>();
  readonly busy = input(false);
  readonly cheapen = output<void>();
  readonly fit = output<void>();
  readonly setBudget = output<number>();
  money = money;
  plural = plural;
  newBudget: number | null = null;

  segments = computed(() => {
    const b = this.trip().budget;
    const base = Math.max(b.totalBudget, b.planned, 1);
    return [
      { key: 'stay', label: 'Stay', value: b.accommodation, color: '#5df0a8' },
      { key: 'food', label: 'Food', value: b.food, color: '#ff7aa2' },
      { key: 'act', label: 'Activities', value: b.activities, color: '#a88bff' },
      { key: 'tr', label: 'Transport', value: b.transport, color: '#5aa9ff' },
    ].map(s => ({ ...s, pct: (s.value / base) * 100 }));
  });

  pct = computed(() => Math.round((this.trip().budget.planned / Math.max(1, this.trip().budget.totalBudget)) * 100));
}
