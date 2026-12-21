import { Component, input, output } from '@angular/core';
import { Weather } from '../core/models';
import { dateLabel } from '../utils/format';

@Component({
  selector: 'app-weather-panel',
  template: `
    @let w = weather();
    @if (!w) {
      <div class="empty"><span class="spinner"></span></div>
    } @else if (!w.available) {
      <div class="empty">{{ w.coverage }}</div>
    } @else {
      <p class="muted small">{{ w.coverage }}</p>
      @for (d of w.days; track d.dayNumber) {
        <div class="wday" [class.wet]="d.wet">
          <div class="icon">{{ icon(d) }}</div>
          <div class="grow">
            <b>Day {{ d.dayNumber }}</b> <span class="muted small">{{ dateLabel(d.date) }}</span>
            <div>{{ d.summary }}@if (d.tempMaxC != null) { · {{ d.tempMinC }}–{{ d.tempMaxC }} °C }@if (d.precipitationProbability != null) { · {{ d.precipitationProbability }}% rain }</div>
            @for (a of d.advice; track a) { <div class="advice">{{ a }}</div> }
          </div>
          @if (d.wet) { <button class="btn btn-sm" [disabled]="busy()" (click)="rainPlan.emit(d.dayNumber)">Rain plan</button> }
        </div>
      }
    }
  `,
  styles: [`
    .wday { display: flex; gap: 12px; align-items: flex-start; background: rgba(255,255,255,.035); border: 1px solid var(--line); border-radius: 14px; padding: 12px 14px; margin-bottom: 8px; font-size: 14px; line-height: 1.5; }
    .wday.wet { border-color: rgba(90,169,255,.4); background: rgba(90,169,255,.07); }
    .icon { font-size: 26px; width: 42px; height: 42px; display: grid; place-items: center; border-radius: 12px; background: rgba(255,255,255,.04); flex: none; }
    .advice { font-size: 12.5px; color: #9cc8ff; margin-top: 4px; }
  `],
})
export class WeatherPanelComponent {
  readonly weather = input<Weather | null>(null);
  readonly busy = input(false);
  readonly rainPlan = output<number>();
  dateLabel = dateLabel;

  icon(d: { summary: string; wet: boolean }): string {
    const s = d.summary.toLowerCase();
    if (s.includes('thunder')) return '⛈';
    if (s.includes('snow')) return '❄';
    if (d.wet || s.includes('rain') || s.includes('drizzle')) return '🌧';
    if (s.includes('fog')) return '🌫';
    if (s.includes('clear')) return '☀';
    if (s.includes('no forecast')) return '❔';
    return '⛅';
  }
}
