import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { ApiService } from './api.service';
import { AuthResponse, User } from './models';

const TOKEN_KEY = 'travelmind.token';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private api = inject(ApiService);
  private router = inject(Router);

  readonly user = signal<User | null>(null);
  readonly token = signal<string | null>(localStorage.getItem(TOKEN_KEY));
  readonly isLoggedIn = computed(() => !!this.token() && !this.isExpired(this.token()!));
  readonly isAdmin = computed(() => this.user()?.role === 'ADMIN' || this.claims()?.roles?.includes('ADMIN') === true);

  constructor() {
    if (this.isLoggedIn()) {
      // Deferred: the HTTP interceptor injects this service, so it must finish constructing first.
      queueMicrotask(() => this.refreshUser());
    } else if (this.token()) {
      this.clear();
    }
  }

  login(email: string, password: string): Observable<AuthResponse> {
    return this.api.login(email, password).pipe(tap(r => this.accept(r)));
  }

  register(name: string, email: string, password: string): Observable<AuthResponse> {
    return this.api.register(name, email, password).pipe(tap(r => this.accept(r)));
  }

  refreshUser(): void {
    this.api.me().subscribe({ next: u => this.user.set(u), error: () => undefined });
  }

  logout(): void {
    this.clear();
    this.router.navigateByUrl('/login');
  }

  clear(): void {
    localStorage.removeItem(TOKEN_KEY);
    this.token.set(null);
    this.user.set(null);
  }

  private accept(r: AuthResponse): void {
    localStorage.setItem(TOKEN_KEY, r.token);
    this.token.set(r.token);
    this.user.set(r.user);
    this.refreshUser();
  }

  private claims(): { exp?: number; roles?: string[] } | null {
    const t = this.token();
    if (!t) return null;
    try {
      return JSON.parse(atob(t.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    } catch {
      return null;
    }
  }

  private isExpired(token: string): boolean {
    try {
      const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
      return typeof payload.exp === 'number' && payload.exp * 1000 < Date.now();
    } catch {
      return true;
    }
  }
}
