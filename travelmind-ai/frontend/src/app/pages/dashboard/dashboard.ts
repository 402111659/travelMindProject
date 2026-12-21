import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { Place, TripSummary } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { categoryMeta, dateLabel, money, plural } from '../../utils/format';
import { IconComponent } from '../../components/icon';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, IconComponent],
  template: `
    <div class="page">
      <header class="page-head rise">
        <div>
          <span class="eyebrow">Your trips</span>
          <h1>Hi {{ firstName() }}, where to next?</h1>
          <p class="muted sub">Your drafts, upcoming adventures and past trips, all in one place.</p>
        </div>
        <a routerLink="/trips/new" class="btn btn-primary"><app-icon name="plus" /> Plan a new trip</a>
      </header>

      <div class="tabs rise" style="--rd:80ms">
        @for (t of tabs; track t.key) {
          <button class="chip" [class.on]="tab() === t.key" (click)="tab.set(t.key)">{{ t.label }} <span class="count">{{ count(t.key) }}</span></button>
        }
      </div>

      @if (loading()) {
        <div class="grid">
          @for (x of [1, 2, 3]; track x) { <div class="skeleton sk"></div> }
        </div>
      } @else if (visible().length === 0) {
        <div class="empty-card rise">
          <div class="empty-icon"><app-icon name="globe" /></div>
          <h3>No trips here yet</h3>
          <p class="muted">Pick a destination, a budget and what you enjoy. TravelMind does the rest.</p>
          <a routerLink="/trips/new" class="btn btn-primary">Plan a trip <app-icon name="arrow" /></a>
        </div>
      } @else {
        <div class="grid">
          @for (t of visible(); track t.id; let i = $index) {
            <a class="trip rise" [style.--rd]="i * 60 + 'ms'" [routerLink]="['/trips', t.id]">
              <div class="cover" [style.background-image]="t.coverImage ? 'linear-gradient(180deg, transparent 40%, rgba(4,6,15,.85)), url(' + t.coverImage + '), radial-gradient(120% 90% at 0% 0%, rgba(93,240,168,.3), transparent 55%), linear-gradient(135deg, #12305a, #0a1230)' : null">
                @if (!t.coverImage) { <span class="initial">{{ t.destination.charAt(0) }}</span> }
                <em class="status" [class.draft]="t.status === 'DRAFT'">{{ t.status === 'DRAFT' ? 'Draft' : t.upcoming ? 'Upcoming' : 'Planned' }}</em>
                <button class="del" title="Delete trip" aria-label="Delete trip" (click)="remove(t, $event)"><app-icon name="close" /></button>
              </div>
              <div class="body">
                <h3>{{ t.title }}</h3>
                <p class="muted small place"><app-icon name="pin" /> {{ t.destination }}</p>
                <p class="small when"><app-icon name="calendar" />
                  {{ t.startDate ? dateLabel(t.startDate) + ' – ' + dateLabel(t.endDate) : plural(t.durationDays, 'day') + ', no dates yet' }}
                </p>
                <div class="foot"><span class="muted small">{{ plural(t.stopCount, 'stop') }}</span><b>{{ money(t.totalBudget, t.currency) }}</b></div>
              </div>
            </a>
          }
        </div>
      }

      @if (saved().length) {
        <h2 class="saved-title">Saved places</h2>
        <div class="saved">
          @for (p of saved(); track p.id) {
            <div class="saved-item">
              <span class="dot" [style.background]="meta(p.category).color">{{ meta(p.category).icon }}</span>
              <div class="grow"><b>{{ p.name }}</b><br /><small class="muted">{{ meta(p.category).label }}{{ p.address ? ' · ' + p.address : '' }}</small></div>
              <a class="btn btn-sm" [href]="p.directionsUrl" target="_blank" rel="noopener">Directions</a>
              <button class="btn btn-sm btn-ghost btn-icon" (click)="unsave(p)" title="Remove from saved" aria-label="Remove from saved"><app-icon name="close" /></button>
            </div>
          }
        </div>
      }
    </div>
  `,
  styles: [`
    .sub { margin: 10px 0 0; }
    .tabs { display: flex; gap: 8px; margin-bottom: 24px; flex-wrap: wrap; }
    .count { font-size: 11.5px; opacity: .75; padding: 1px 7px; border-radius: 99px; background: rgba(255,255,255,.08); }
    .chip.on .count { background: rgba(3,32,24,.15); }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(270px, 1fr)); gap: 18px; }
    .sk { height: 270px; }
    .trip {
      position: relative; overflow: hidden; border-radius: var(--radius); background: var(--glass); border: 1px solid var(--line);
      backdrop-filter: blur(14px); color: inherit; text-decoration: none !important; display: flex; flex-direction: column;
      transition: translate .3s ease, border-color .3s, box-shadow .3s;
    }
    .trip:hover { translate: 0 -4px; border-color: rgba(93,240,168,.35); box-shadow: 0 24px 60px -30px rgba(93,240,168,.35); }
    .cover {
      height: 140px; position: relative; display: grid; place-items: center; background-size: cover; background-position: center;
      background-image:
        radial-gradient(120% 90% at 0% 0%, rgba(93,240,168,.35), transparent 55%),
        radial-gradient(120% 120% at 100% 100%, rgba(58,108,255,.45), transparent 60%),
        repeating-linear-gradient(0deg, rgba(150,175,230,.07) 0 1px, transparent 1px 22px),
        repeating-linear-gradient(90deg, rgba(150,175,230,.07) 0 1px, transparent 1px 22px),
        linear-gradient(135deg, #0b1430, #060a18);
    }
    .initial { font-size: 56px; font-weight: 800; letter-spacing: -.04em; background: linear-gradient(180deg, #fff, var(--accent)); -webkit-background-clip: text; background-clip: text; color: transparent; }
    .status {
      position: absolute; top: 12px; left: 12px; font-style: normal; font-size: 11.5px; font-weight: 700; letter-spacing: .02em;
      color: var(--accent); background: rgba(4,6,15,.7); border: 1px solid rgba(93,240,168,.3); padding: 4px 10px; border-radius: 99px; backdrop-filter: blur(8px);
    }
    .status.draft { color: var(--warning); border-color: rgba(255,210,122,.3); }
    .del {
      position: absolute; top: 10px; right: 10px; width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center; cursor: pointer;
      color: var(--muted); background: rgba(4,6,15,.7); border: 1px solid var(--line-strong); opacity: 0; transition: opacity .2s, color .2s; font-size: 15px;
    }
    .trip:hover .del, .del:focus-visible { opacity: 1; }
    .del:hover { color: var(--danger); }
    @media (hover: none) { .del { opacity: 1; } }
    .body { padding: 16px 18px 18px; display: flex; flex-direction: column; gap: 6px; flex: 1; }
    .body h3 { font-size: 17px; margin: 0 0 2px; }
    .body p { margin: 0; display: flex; align-items: center; gap: 7px; }
    .body p app-icon { color: var(--muted-2); }
    .foot { display: flex; justify-content: space-between; align-items: center; margin-top: auto; padding-top: 12px; border-top: 1px solid var(--line); }
    .foot b { color: var(--accent); }
    .empty-card { text-align: center; padding: 56px 24px; border-radius: var(--radius-lg); background: var(--glass); border: 1px dashed var(--line-strong); }
    .empty-icon { font-size: 34px; color: var(--accent); margin-bottom: 10px; }
    .saved-title { margin-top: 48px; font-size: 22px; }
    .saved { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 12px; }
    .saved-item { display: flex; gap: 12px; align-items: center; padding: 12px 14px; border-radius: 14px; background: var(--glass); border: 1px solid var(--line); }
    .dot { width: 36px; height: 36px; border-radius: 50%; display: grid; place-items: center; color: #fff; flex: none; }
    @media (max-width: 560px) { .page-head .btn { width: 100%; } .saved { grid-template-columns: 1fr; } }
  `],
})
export class DashboardPage implements OnInit {
  private api = inject(ApiService);
  private auth = inject(AuthService);
  private toast = inject(ToastService);
  private router = inject(Router);
  money = money;
  dateLabel = dateLabel;
  plural = plural;
  meta = categoryMeta;
  trips = signal<TripSummary[]>([]);
  saved = signal<Place[]>([]);
  loading = signal(true);
  tab = signal<'all' | 'upcoming' | 'past' | 'draft'>('all');
  tabs = [
    { key: 'all' as const, label: 'All' },
    { key: 'upcoming' as const, label: 'Upcoming' },
    { key: 'past' as const, label: 'Previous' },
    { key: 'draft' as const, label: 'Drafts' },
  ];
  firstName = computed(() => this.auth.user()?.name?.split(' ')[0] ?? 'traveller');
  visible = computed(() => this.trips().filter(t => this.matches(t, this.tab())));

  ngOnInit(): void {
    this.api.trips().subscribe({
      next: t => { this.trips.set(t); this.loading.set(false); },
      error: e => { this.toast.error(e); this.loading.set(false); },
    });
    this.api.savedPlaces().subscribe({ next: p => this.saved.set(p), error: () => undefined });
  }

  count(key: 'all' | 'upcoming' | 'past' | 'draft'): number {
    return this.trips().filter(t => this.matches(t, key)).length;
  }

  private matches(t: TripSummary, key: string): boolean {
    const today = new Date().toISOString().slice(0, 10);
    switch (key) {
      case 'upcoming': return t.upcoming;
      case 'past': return !!t.endDate && t.endDate < today;
      case 'draft': return t.status === 'DRAFT';
      default: return true;
    }
  }

  remove(t: TripSummary, ev: Event): void {
    ev.preventDefault();
    ev.stopPropagation();
    if (!confirm(`Delete "${t.title}"? This can't be undone.`)) return;
    this.api.deleteTrip(t.id).subscribe({
      next: () => { this.trips.update(list => list.filter(x => x.id !== t.id)); this.toast.success('Trip deleted'); },
      error: e => this.toast.error(e),
    });
  }

  unsave(p: Place): void {
    this.api.unsavePlace(p.id).subscribe(() => this.saved.update(s => s.filter(x => x.id !== p.id)));
  }
}
