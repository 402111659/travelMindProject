import { AfterViewInit, Component, ElementRef, NgZone, OnDestroy, inject, input, viewChild } from '@angular/core';
import type { PlanetScene } from './planet-scene';

/**
 * Fixed, full-screen WebGL planet behind the page. It never takes clicks or scrolling, pauses while the tab
 * is hidden, and quietly falls back to the CSS nebula when WebGL isn't available.
 */
@Component({
  selector: 'app-planet-bg',
  template: `<div class="nebula" aria-hidden="true"></div><canvas #canvas class="planet-canvas" aria-hidden="true"></canvas>`,
  styles: [`
    :host { position: fixed; inset: 0; z-index: 0; pointer-events: none; display: block; }
    .nebula {
      position: absolute; inset: 0;
      background:
        radial-gradient(70% 60% at 100% 0%, rgba(58,108,255,.22), transparent 60%),
        radial-gradient(60% 55% at 0% 100%, rgba(58,108,255,.18), transparent 60%),
        radial-gradient(40% 35% at 8% 92%, rgba(193,250,255,.07), transparent 70%),
        radial-gradient(120% 90% at 50% 50%, #040a1e 0%, #04060f 70%);
    }
    .nebula::after {
      content: ''; position: absolute; inset: -20%;
      background: radial-gradient(35% 30% at 85% 12%, rgba(58,108,255,.18), transparent 70%),
                  radial-gradient(30% 28% at 12% 88%, rgba(93,240,168,.06), transparent 70%);
      animation: drift 18s ease-in-out infinite alternate;
    }
    @keyframes drift { to { transform: translate3d(3%, -2%, 0) scale(1.05); } }
    .planet-canvas { position: absolute; inset: 0; width: 100vw; height: 100vh; display: block; opacity: 0; transition: opacity 1.2s ease; }
    .planet-canvas.ready { opacity: 1; }
    @media (prefers-reduced-motion: reduce) { .nebula::after { animation: none; } }
  `],
})
export class PlanetBgComponent implements AfterViewInit, OnDestroy {
  /** Follow the page scroll (landing page) or hold a fixed pose (sign-in pages). */
  readonly scroll = input(true);
  readonly pose = input<{ x: number; y: number; s: number } | undefined>(undefined);

  private canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('canvas');
  private zone = inject(NgZone);
  private scene?: PlanetScene;
  private onResize = () => this.scene?.resize();
  private onVisibility = () => (document.hidden ? this.scene?.stop() : this.scene?.start());

  ngAfterViewInit(): void {
    if (!hasWebGL()) return;
    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    // Three.js is loaded only on the pages that show the planet.
    import('./planet-scene').then(({ PlanetScene }) => {
      this.zone.runOutsideAngular(() => {
        try {
          this.scene = new PlanetScene(this.canvas().nativeElement, { scroll: this.scroll(), reducedMotion, pose: this.pose() });
          this.scene.start();
          window.addEventListener('resize', this.onResize);
          document.addEventListener('visibilitychange', this.onVisibility);
        } catch (e) {
          console.warn('Planet background unavailable', e);
        }
      });
    });
  }

  ngOnDestroy(): void {
    window.removeEventListener('resize', this.onResize);
    document.removeEventListener('visibilitychange', this.onVisibility);
    this.scene?.dispose();
  }
}

function hasWebGL(): boolean {
  try {
    const c = document.createElement('canvas');
    return !!(c.getContext('webgl2') || c.getContext('webgl'));
  } catch {
    return false;
  }
}
