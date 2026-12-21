import { Component, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { ChatMessage, SuggestedAction } from '../core/models';
import { errorMessage } from '../core/toast.service';

@Component({
  selector: 'app-chat-panel',
  imports: [FormsModule],
  template: `
    <div class="log" #log>
      @if (messages().length === 0) {
        <div class="intro">
          <p>Ask me about your trip. For example:</p>
          @for (q of examples; track q) { <button class="chip" (click)="ask(q)">{{ q }}</button> }
        </div>
      }
      @for (m of messages(); track $index) {
        <div class="msg" [class.me]="m.role === 'user'">
          <div class="bubble">{{ m.content }}</div>
          @if (m.actions?.length) {
            <div class="acts">
              @for (a of m.actions; track a.type + (a.dayNumber ?? '') + (a.amount ?? '')) {
                <button class="btn btn-sm btn-primary" [disabled]="busy()" (click)="action.emit(a)">{{ a.label }}</button>
              }
            </div>
          }
        </div>
      }
      @if (thinking()) { <div class="msg"><div class="bubble typing"><span class="spinner"></span></div></div> }
    </div>
    <form class="composer" (ngSubmit)="ask(draft)">
      <input name="q" [(ngModel)]="draft" placeholder="Ask about restaurants, costs, the route…" maxlength="1000" autocomplete="off" />
      <button class="btn btn-primary" [disabled]="!draft.trim() || thinking()">Send</button>
    </form>
    <p class="muted small note">The assistant only suggests changes. Nothing changes until you press a button.</p>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; height: 100%; min-height: 380px; }
    .log { flex: 1; overflow: auto; display: flex; flex-direction: column; gap: 10px; padding-bottom: 8px; }
    .intro { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; color: var(--muted); }
    .intro .chip { white-space: normal; text-align: left; }
    .intro p { margin: 0; }
    .msg { display: flex; flex-direction: column; align-items: flex-start; gap: 6px; }
    .msg.me { align-items: flex-end; }
    .bubble { background: rgba(255,255,255,.045); border: 1px solid var(--line); border-radius: 16px 16px 16px 4px; padding: 10px 13px; max-width: 92%; white-space: pre-wrap; line-height: 1.5; font-size: 14px; }
    .me .bubble { background: linear-gradient(180deg, var(--accent), var(--accent-2)); color: var(--accent-ink); border-color: transparent; border-radius: 16px 16px 4px 16px; font-weight: 500; }
    .acts { display: flex; flex-wrap: wrap; gap: 6px; }
    .composer { display: flex; gap: 8px; }
    .note { margin: 6px 0 0; }
  `],
})
export class ChatPanelComponent {
  private api = inject(ApiService);
  readonly tripId = input.required<number>();
  readonly busy = input(false);
  readonly action = output<SuggestedAction>();
  private logEl = viewChild<ElementRef<HTMLDivElement>>('log');

  messages = signal<ChatMessage[]>([]);
  thinking = signal(false);
  draft = '';
  examples = ['How can I save money?', 'Where do we eat on day 1?', 'What if it rains on day 2?', 'Can you cut our travel time?'];

  ask(q: string): void {
    const text = q.trim();
    if (!text || this.thinking()) return;
    const history = this.messages();
    this.messages.set([...history, { role: 'user', content: text }]);
    this.draft = '';
    this.thinking.set(true);
    this.scroll();
    this.api.chat(this.tripId(), text, history).subscribe({
      next: r => {
        this.messages.update(m => [...m, { role: 'assistant', content: r.reply, actions: r.actions }]);
        this.thinking.set(false);
        this.scroll();
      },
      error: e => {
        this.messages.update(m => [...m, { role: 'assistant', content: errorMessage(e, 'Sorry, I could not answer that right now.') }]);
        this.thinking.set(false);
      },
    });
  }

  private scroll(): void {
    setTimeout(() => {
      const el = this.logEl()?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
