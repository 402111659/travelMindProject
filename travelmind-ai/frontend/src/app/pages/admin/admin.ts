import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { AdminStats, AdminUser, Report } from '../../core/models';
import { ToastService } from '../../core/toast.service';

@Component({
  selector: 'app-admin',
  imports: [DatePipe],
  template: `
    <div class="page">
      <header class="page-head rise">
        <div><span class="eyebrow">Control room</span><h1>Admin</h1></div>
      </header>
      @if (stats(); as s) {
        <div class="kpis rise" style="--rd:60ms">
          <div class="card kpi"><small>Users</small><b>{{ s.users }}</b><span class="muted small">{{ s.admins }} admin{{ s.admins === 1 ? '' : 's' }}</span></div>
          <div class="card kpi"><small>Trips</small><b>{{ s.trips }}</b><span class="muted small">{{ s.tripsLast7Days }} in the last 7 days</span></div>
          <div class="card kpi"><small>AI provider</small><b class="sm">{{ s.aiProvider }}</b><span class="muted small">{{ aiCalls(s) }} calls today</span></div>
          <div class="card kpi"><small>Open reports</small><b [class.warn]="s.openReports > 0">{{ s.openReports }}</b><a class="small" [href]="api.url('/actuator/health')" target="_blank">Service health</a></div>
        </div>

        <div class="cols">
          <div class="card">
            <h3>Popular destinations</h3>
            @for (d of s.popularDestinations; track d.destination) {
              <div class="bar-row"><span class="grow">{{ d.destination }}</span><span class="bar" [style.width.px]="barWidth(d.trips, s)"></span><b>{{ d.trips }}</b></div>
            } @empty { <p class="muted">No trips yet.</p> }
          </div>
          <div class="card">
            <h3>AI and service usage (24 h)</h3>
            <table>
              <thead><tr><th>Kind</th><th>Provider</th><th>Result</th><th>Count</th></tr></thead>
              <tbody>
                @for (u of s.usageLast24h; track $index) {
                  <tr><td>{{ u.kind }}</td><td>{{ u.provider }}</td><td [class.bad]="!u.success">{{ u.success ? 'OK' : 'Failed' }}</td><td>{{ u.total }}</td></tr>
                } @empty { <tr><td colspan="4" class="muted">No AI calls in the last day.</td></tr> }
              </tbody>
            </table>
            @if (s.recentErrors.length) {
              <h4>Recent errors</h4>
              @for (e of s.recentErrors; track $index) { <div class="err small"><b>{{ e.at | date: 'short' }}</b> {{ e.kind }} · {{ e.provider }}: {{ e.detail }}</div> }
            }
          </div>
        </div>
      }

      <div class="card">
        <h3>Reported shared trips</h3>
        <table>
          <thead><tr><th>When</th><th>Reason</th><th>Status</th><th></th></tr></thead>
          <tbody>
            @for (r of reports(); track r.id) {
              <tr>
                <td>{{ r.createdAt | date: 'short' }}</td>
                <td>{{ r.reason }} <a [href]="'/shared/' + r.shareToken" target="_blank" class="small">view</a></td>
                <td>{{ r.status }}</td>
                <td class="acts">
                  @if (r.status === 'OPEN') {
                    <button class="btn btn-sm btn-danger" (click)="resolve(r, true)">Take down</button>
                    <button class="btn btn-sm" (click)="resolve(r, false)">Dismiss</button>
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="4" class="muted">No reports.</td></tr> }
          </tbody>
        </table>
      </div>

      <div class="card">
        <h3>Users</h3>
        <table>
          <thead><tr><th>Name</th><th>Email</th><th>Trips</th><th>Joined</th><th>Role</th><th>Status</th></tr></thead>
          <tbody>
            @for (u of users(); track u.id) {
              <tr [class.off]="!u.enabled">
                <td>{{ u.name }}</td><td>{{ u.email }}</td><td>{{ u.trips }}</td><td>{{ u.createdAt | date: 'mediumDate' }}</td>
                <td><button class="btn btn-sm" [disabled]="u.id === me()" (click)="toggleRole(u)">{{ u.role }}</button></td>
                <td><button class="btn btn-sm" [disabled]="u.id === me()" (click)="toggleEnabled(u)">{{ u.enabled ? 'Active' : 'Disabled' }}</button></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </div>
  `,
  styles: [`
    .kpis { display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin-bottom: 18px; }
    .kpi { display: flex; flex-direction: column; gap: 4px; }
    .kpi small { color: var(--muted); font-size: 12px; letter-spacing: .12em; text-transform: uppercase; }
    .kpi b { font-size: 34px; font-weight: 800; letter-spacing: -.02em; background: linear-gradient(180deg, #fff, var(--accent)); -webkit-background-clip: text; background-clip: text; color: transparent; }
    .kpi b.sm { font-size: 17px; padding: 12px 0 8px; }
    .kpi b.warn { background: linear-gradient(180deg, #fff, var(--danger)); -webkit-background-clip: text; background-clip: text; }
    .cols { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin-bottom: 4px; }
    .card { margin-bottom: 14px; overflow-x: auto; }
    h3 { font-size: 17px; margin-bottom: 14px; }
    table { width: 100%; border-collapse: collapse; font-size: 14px; }
    th, td { text-align: left; padding: 10px 8px; border-bottom: 1px solid var(--line); white-space: nowrap; }
    th { color: var(--muted-2); font-weight: 600; font-size: 12px; text-transform: uppercase; letter-spacing: .08em; }
    tbody tr:hover td { background: rgba(255,255,255,.02); }
    .bad { color: var(--danger); font-weight: 600; }
    tr.off td { opacity: .5; }
    .bar-row { display: flex; align-items: center; gap: 10px; padding: 6px 0; }
    .bar { height: 8px; border-radius: 9px; background: linear-gradient(90deg, var(--accent-2), var(--accent)); box-shadow: 0 0 12px rgba(93,240,168,.35); }
    .err { padding: 6px 0; border-bottom: 1px dashed var(--line); color: var(--muted); white-space: normal; }
    .acts { display: flex; gap: 6px; }
    @media (max-width: 820px) { .kpis, .cols { grid-template-columns: 1fr 1fr; } .cols { grid-template-columns: 1fr; } }
    @media (max-width: 420px) { .kpis { grid-template-columns: 1fr; } }
  `],
})
export class AdminPage implements OnInit {
  protected api = inject(ApiService);
  private auth = inject(AuthService);
  private toast = inject(ToastService);
  stats = signal<AdminStats | null>(null);
  users = signal<AdminUser[]>([]);
  reports = signal<Report[]>([]);
  me = () => this.auth.user()?.id;

  ngOnInit(): void {
    this.api.adminStats().subscribe({ next: s => this.stats.set(s), error: e => this.toast.error(e) });
    this.api.adminUsers().subscribe({ next: u => this.users.set(u), error: e => this.toast.error(e) });
    this.api.adminReports().subscribe({ next: r => this.reports.set(r), error: () => undefined });
  }

  aiCalls(s: AdminStats): number {
    return s.usageLast24h.reduce((n, u) => n + u.total, 0);
  }

  barWidth(n: number, s: AdminStats): number {
    const max = Math.max(...s.popularDestinations.map(d => d.trips), 1);
    return Math.round((n / max) * 140);
  }

  toggleRole(u: AdminUser): void {
    this.update(u, { role: u.role === 'ADMIN' ? 'USER' : 'ADMIN' });
  }

  toggleEnabled(u: AdminUser): void {
    this.update(u, { enabled: !u.enabled });
  }

  private update(u: AdminUser, body: { role?: string; enabled?: boolean }): void {
    this.api.adminUpdateUser(u.id, body).subscribe({
      next: nu => this.users.update(list => list.map(x => (x.id === nu.id ? nu : x))),
      error: e => this.toast.error(e),
    });
  }

  resolve(r: Report, takeDown: boolean): void {
    this.api.adminUpdateReport(r.id, { status: takeDown ? 'RESOLVED' : 'DISMISSED', removeShare: takeDown }).subscribe({
      next: nr => { this.reports.update(list => list.map(x => (x.id === nr.id ? nr : x))); this.toast.success(takeDown ? 'Share link removed' : 'Report dismissed'); },
      error: e => this.toast.error(e),
    });
  }
}
