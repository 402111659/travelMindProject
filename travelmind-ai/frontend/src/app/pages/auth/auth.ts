import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { errorMessage } from '../../core/toast.service';
import { BrandComponent } from '../../components/brand';
import { IconComponent } from '../../components/icon';
import { PlanetBgComponent } from '../../components/planet/planet-bg';

@Component({
  selector: 'app-auth',
  imports: [FormsModule, RouterLink, PlanetBgComponent, BrandComponent, IconComponent],
  template: `
    <app-planet-bg [scroll]="false" [pose]="pose" />
    <div class="auth">
      <nav class="nav">
        <a routerLink="/" class="brand-link" aria-label="TravelMind home"><app-brand /></a>
        <a routerLink="/" class="btn btn-ghost btn-sm"><app-icon name="back" /> Home</a>
      </nav>
      <div class="wrap">
        <form class="panel rise" (ngSubmit)="submit()" #f="ngForm">
          <span class="eyebrow">{{ mode === 'login' ? 'Welcome back' : 'Start exploring' }}</span>
          <h1>{{ mode === 'login' ? 'Sign in to TravelMind' : 'Create your account' }}</h1>
          <p class="muted">{{ mode === 'login' ? 'Pick up your trips right where you left them.' : 'Save trips, build your travel profile and share plans with friends.' }}</p>
          @if (mode === 'register') {
            <label class="field">Name <input name="name" [(ngModel)]="name" required maxlength="100" autocomplete="name" placeholder="Your name" /></label>
          }
          <label class="field">Email <input name="email" type="email" [(ngModel)]="email" required autocomplete="email" placeholder="you@example.com" /></label>
          <label class="field">Password
            <input name="password" type="password" [(ngModel)]="password" required [minlength]="mode === 'register' ? 8 : 1"
                   [autocomplete]="mode === 'login' ? 'current-password' : 'new-password'" placeholder="••••••••" />
            @if (mode === 'register') { <small>At least 8 characters.</small> }
          </label>
          @if (error()) { <p class="error-text">{{ error() }}</p> }
          <button class="btn btn-primary btn-block" type="submit" [disabled]="busy() || f.invalid">
            @if (busy()) { <span class="spinner"></span> }
            {{ mode === 'login' ? 'Sign in' : 'Create account' }} <app-icon name="arrow" />
          </button>
          <p class="muted small switch">
            @if (mode === 'login') { New here? <a routerLink="/register">Create an account</a> }
            @else { Already have an account? <a routerLink="/login">Sign in</a> }
          </p>
        </form>
      </div>
    </div>
  `,
  styles: [`
    :host { display: block; min-height: 100vh; min-height: 100dvh; position: relative; }
    .auth { position: relative; z-index: 1; min-height: 100vh; min-height: 100dvh; display: flex; flex-direction: column; }
    .nav { width: 100%; max-width: var(--maxw); margin: 0 auto; padding: 22px 24px; display: flex; align-items: center; justify-content: space-between; }
    .brand-link { text-decoration: none !important; }
    .wrap { flex: 1; display: flex; align-items: center; justify-content: flex-start; width: 100%; max-width: var(--maxw); margin: 0 auto; padding: 24px 24px 64px; }
    .panel {
      width: 100%; max-width: 440px; display: flex; flex-direction: column; gap: 16px; padding: 38px 34px;
      background: var(--glass-2); border: 1px solid var(--line-strong); border-radius: var(--radius-lg); box-shadow: var(--shadow);
      backdrop-filter: blur(18px); -webkit-backdrop-filter: blur(18px);
    }
    .eyebrow { margin-bottom: -4px; }
    h1 { font-size: 30px; margin: 0; }
    .panel > p.muted { margin: -6px 0 6px; line-height: 1.55; }
    .btn-block { margin-top: 6px; padding: 13px 20px; }
    .switch { text-align: center; margin: 4px 0 0; }
    @media (max-width: 900px) { .wrap { justify-content: center; align-items: flex-start; padding-top: 4vh; } }
    @media (max-width: 480px) { .panel { padding: 28px 22px; } h1 { font-size: 26px; } .nav { padding: 16px 18px; } }
  `],
})
export class AuthPage {
  private auth = inject(AuthService);
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  mode: 'login' | 'register' = this.route.snapshot.data['mode'];
  /** The planet sits to the right of the form on wide screens and low behind it on phones. */
  readonly pose = window.innerWidth > 900 ? { x: 2.5, y: -0.6, s: 1.2 } : { x: 0, y: -3.9, s: 1.35 };
  name = '';
  email = '';
  password = '';
  busy = signal(false);
  error = signal<string | null>(null);

  submit(): void {
    this.busy.set(true);
    this.error.set(null);
    const req = this.mode === 'login'
      ? this.auth.login(this.email, this.password)
      : this.auth.register(this.name, this.email, this.password);
    req.subscribe({
      next: () => {
        const next = this.route.snapshot.queryParamMap.get('next');
        this.router.navigateByUrl(next && next.startsWith('/') ? next : this.mode === 'register' ? '/trips/new' : '/trips');
      },
      error: err => {
        this.error.set(errorMessage(err));
        this.busy.set(false);
      },
    });
  }
}
