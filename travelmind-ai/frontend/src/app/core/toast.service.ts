import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';

export interface Toast {
  id: number;
  text: string;
  kind: 'info' | 'success' | 'error';
}

@Injectable({ providedIn: 'root' })
export class ToastService {
  readonly toasts = signal<Toast[]>([]);
  private next = 1;

  show(text: string, kind: Toast['kind'] = 'info', ms = 4500): void {
    const id = this.next++;
    this.toasts.update(t => [...t, { id, text, kind }]);
    setTimeout(() => this.dismiss(id), ms);
  }

  success(text: string): void {
    this.show(text, 'success');
  }

  error(err: unknown, fallback = 'Something went wrong. Please try again.'): void {
    this.show(errorMessage(err, fallback), 'error', 7000);
  }

  dismiss(id: number): void {
    this.toasts.update(t => t.filter(x => x.id !== id));
  }
}

export function errorMessage(err: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) return 'Cannot reach the server. Is the backend running?';
    const body = err.error as { message?: string; fields?: Record<string, string> } | null;
    if (body?.fields) {
      const first = Object.entries(body.fields)[0];
      if (first) return `${first[0]}: ${first[1]}`;
    }
    if (body?.message) return body.message;
  }
  return fallback;
}
