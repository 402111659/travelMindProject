import { AfterViewInit, Component, ElementRef, NgZone, OnDestroy, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import Lenis from 'lenis';
import { IconComponent } from '../../components/icon';
import { PlanetBgComponent } from '../../components/planet/planet-bg';
import { BrandComponent } from '../../components/brand';

interface Feature { icon: string; title: string; text: string; }

@Component({
  selector: 'app-home',
  imports: [RouterLink, IconComponent, PlanetBgComponent, BrandComponent],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class HomePage implements AfterViewInit, OnDestroy {
  private host = inject<ElementRef<HTMLElement>>(ElementRef);
  private zone = inject(NgZone);
  private observer?: IntersectionObserver;
  private lenis?: Lenis;
  private raf = 0;
  readonly year = new Date().getFullYear();

  readonly sources = ['OpenStreetMap', 'OpenFreeMap', 'MapLibre', 'Open-Meteo', 'Wikimedia', 'Gemini'];

  readonly features: Feature[] = [
    { icon: 'globe', title: 'Map-first planning', text: 'Every stop is a pin on a live map, with the route, travel times and filters for price and category.' },
    { icon: 'analytics', title: 'A budget that adds up', text: 'The server keeps the totals. Every price is marked free, listed or estimated, so nothing is passed off as fact.' },
    { icon: 'bolt', title: 'AI with guard rails', text: 'The AI only picks from real OpenStreetMap places near you and explains each choice. No made-up restaurants.' },
    { icon: 'workflow', title: 'Edit anything', text: 'Drag stops between days, swap in cheaper options, tidy the route or get a rainy-day plan in one tap.' },
    { icon: 'leads', title: 'Made for groups', text: 'Plan for one or a crowd. Costs follow your group size and travel style, from backpacker to luxury.' },
    { icon: 'shield', title: 'Private by default', text: 'Share a read-only link when you want to. Your email, profile and other trips stay yours.' },
  ];

  readonly bars = [62, 88, 47, 95, 71, 80, 58];
  readonly rows = [
    { label: 'Stay', w: 90 },
    { label: 'Food', w: 72 },
    { label: 'Activities', w: 48 },
    { label: 'Transport', w: 34 },
  ];
  readonly stats = [
    { value: 'R0', label: 'Cost to run it yourself' },
    { value: '9', label: 'Kinds of places to explore' },
    { value: '100%', label: 'Prices labelled honestly' },
    { value: '14', label: 'Days in a single plan' },
  ];

  ngAfterViewInit(): void {
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const items = this.host.nativeElement.querySelectorAll<HTMLElement>('[data-reveal]');
    if (reduced || !('IntersectionObserver' in window)) {
      items.forEach(el => el.classList.add('in'));
    } else {
      this.observer = new IntersectionObserver(entries => {
        for (const e of entries) {
          if (e.isIntersecting) {
            e.target.classList.add('in');
            this.observer?.unobserve(e.target);
          }
        }
      }, { threshold: 0.18, rootMargin: '0px 0px -8% 0px' });
      items.forEach(el => this.observer!.observe(el));
    }
    if (!reduced) {
      this.zone.runOutsideAngular(() => {
        this.lenis = new Lenis({ duration: 1.15, smoothWheel: true, touchMultiplier: 1.5 });
        const loop = (t: number) => { this.lenis?.raf(t); this.raf = requestAnimationFrame(loop); };
        this.raf = requestAnimationFrame(loop);
      });
    }
  }

  scrollTo(id: string, ev: Event): void {
    ev.preventDefault();
    const el = document.getElementById(id);
    if (!el) return;
    if (this.lenis) this.lenis.scrollTo(el, { offset: -20 });
    else el.scrollIntoView({ behavior: 'smooth' });
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
    cancelAnimationFrame(this.raf);
    this.lenis?.destroy();
  }
}
