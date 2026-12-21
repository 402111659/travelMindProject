import { Component, input } from '@angular/core';

/** The TravelMind wordmark: a mint compass needle and the name. */
@Component({
  selector: 'app-brand',
  template: `
    <span class="mark" aria-hidden="true">
      <svg viewBox="0 0 24 24"><path d="M12 2 15.5 12 12 22 8.5 12Z" class="n"/><circle cx="12" cy="12" r="1.6"/></svg>
    </span>
    <span class="word">TRAVELMIND</span>@if (showAi()) {<span class="ai">AI</span>}
  `,
  styles: [`
    :host { display: inline-flex; align-items: center; gap: 9px; font-weight: 800; font-size: 17px; letter-spacing: .16em; color: var(--ink); }
    .mark { display: grid; place-items: center; width: 26px; height: 26px; color: var(--accent); transform: rotate(35deg); filter: drop-shadow(0 0 10px rgba(93,240,168,.45)); }
    svg { width: 100%; height: 100%; }
    .n { fill: currentColor; }
    circle { fill: #04060f; }
    .ai { font-size: 10px; letter-spacing: .12em; color: var(--accent-ink); background: linear-gradient(180deg, var(--accent), var(--accent-2)); border-radius: 6px; padding: 3px 5px 2px; margin-left: -2px; }
  `],
})
export class BrandComponent {
  readonly showAi = input(true);
}
