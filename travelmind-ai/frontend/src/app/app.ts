import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { setWorkerUrl } from 'maplibre-gl';
import { ApiService } from './core/api.service';
import { AuthService } from './core/auth.service';
import { ToastService } from './core/toast.service';
import { BrandComponent } from './components/brand';
import { IconComponent } from './components/icon';

// MapLibre runs map work in a web worker; the build copies the worker files to /maplibre.
setWorkerUrl(new URL('maplibre/maplibre-gl-worker.mjs', document.baseURI).href);

/** Pages with their own full-screen design and navigation. */
const NO_SHELL = ['/', '/login', '/register'];

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, BrandComponent, IconComponent],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected auth = inject(AuthService);
  protected api = inject(ApiService);
  protected toasts = inject(ToastService);
  protected router = inject(Router);
  protected menuOpen = signal(false);

  private path = toSignal(
    this.router.events.pipe(filter(e => e instanceof NavigationEnd), map(() => this.currentPath())),
    { initialValue: this.currentPath() },
  );
  protected showShell = computed(() => !NO_SHELL.includes(this.path()));
  protected isWorkspace = computed(() => /^\/(trips\/\d+|shared\/)/.test(this.path()));

  private currentPath(): string {
    return this.router.url.split(/[?#]/)[0] || '/';
  }

  initials(name: string | undefined): string {
    return (name ?? '?').split(' ').filter(Boolean).slice(0, 2).map(p => p[0].toUpperCase()).join('');
  }
}
