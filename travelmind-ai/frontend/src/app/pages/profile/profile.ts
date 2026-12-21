import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { Place, User } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { categoryMeta } from '../../utils/format';
import { IconComponent } from '../../components/icon';

const INTERESTS = ['sightseeing', 'culture', 'nature', 'beaches', 'food', 'nightlife', 'shopping', 'adventure', 'family'];
const MAX_BYTES = 2 * 1024 * 1024;

@Component({
  selector: 'app-profile',
  imports: [FormsModule, RouterLink, IconComponent],
  template: `
    <div class="page">
      @if (user(); as u) {
        <section class="hero rise">
          <div class="banner" aria-hidden="true"></div>
          <div class="avatar-wrap">
            <div class="avatar" [class.drag]="dragging()" (dragover)="$event.preventDefault(); dragging.set(true)" (dragleave)="dragging.set(false)" (drop)="onDrop($event)">
              @if (preview() || u.avatarUrl) { <img [src]="preview() ?? api.url(u.avatarUrl)" alt="Your profile picture" /> }
              @else { <span>{{ initials(u.name) }}</span> }
              @if (uploading()) { <div class="overlay"><span class="spinner"></span></div> }
            </div>
            <div class="avatar-actions">
              <label class="btn btn-sm"><app-icon name="user" /> {{ u.avatarUrl ? 'Change photo' : 'Upload photo' }}
                <input type="file" accept="image/png,image/jpeg,image/webp" (change)="onFile($event)" hidden />
              </label>
              @if (u.avatarUrl) { <button class="btn btn-sm btn-ghost" (click)="removeAvatar()">Remove</button> }
            </div>
            <small class="muted">PNG, JPEG or WebP, up to 2 MB. Large photos are resized in your browser first.</small>
          </div>
          <div class="who">
            <h1>{{ u.name }}</h1>
            <p class="muted meta-line">@if (u.homeCity) { <app-icon name="pin" /> {{ u.homeCity }} · }Member since {{ since(u.createdAt) }}@if (u.role === 'ADMIN') { · <b class="admin">Admin</b> }</p>
            @if (u.bio) { <p class="bio">{{ u.bio }}</p> }
            @if (u.favouriteInterests.length) {
              <div class="chips">@for (i of u.favouriteInterests; track i) { <span class="chip on static">{{ i }}</span> }</div>
            }
            <div class="stats">
              <div><b>{{ u.stats?.trips ?? 0 }}</b><small>Trips</small></div>
              <div><b>{{ u.stats?.upcomingTrips ?? 0 }}</b><small>Upcoming</small></div>
              <div><b>{{ u.stats?.countriesOrCities ?? 0 }}</b><small>Destinations</small></div>
              <div><b>{{ u.stats?.savedPlaces ?? 0 }}</b><small>Saved places</small></div>
            </div>
          </div>
        </section>

        <div class="cols">
          <form class="card form rise" style="--rd:80ms" (ngSubmit)="save()">
            <h2>Edit profile</h2>
            <label class="field">Name <input name="name" [(ngModel)]="form.name" required maxlength="100" /></label>
            <label class="field">About you <small>Shown on your profile</small>
              <textarea name="bio" rows="3" [(ngModel)]="form.bio" maxlength="500" placeholder="e.g. Weekend hiker, street-food hunter"></textarea>
            </label>
            <div class="grid-2">
              <label class="field">Home city <input name="city" [(ngModel)]="form.homeCity" maxlength="120" /></label>
              <label class="field">Preferred currency
                <select name="cur" [(ngModel)]="form.preferredCurrency">@for (c of currencies(); track c) { <option [value]="c">{{ c }}</option> }</select>
              </label>
            </div>
            <label class="field">Usual travel style
              <select name="style" [(ngModel)]="form.travelStyle">
                <option value="">No preference</option><option value="BUDGET">Budget</option><option value="MODERATE">Moderate</option><option value="LUXURY">Luxury</option>
              </select>
            </label>
            <div class="field">Favourite things to do <small>Pre-selected when you plan a new trip</small>
              <div class="chips">@for (i of interests; track i) { <button type="button" class="chip" [class.on]="form.favouriteInterests.includes(i)" (click)="toggle(i)">{{ i }}</button> }</div>
            </div>
            <div class="row"><button class="btn btn-primary" [disabled]="saving()">Save changes</button><span class="muted small">{{ u.email }}</span></div>
          </form>

          <div class="card side rise" style="--rd:140ms">
            <h2>Saved places</h2>
            @for (p of saved(); track p.id) {
              <div class="saved">
                <span class="dot" [style.background]="meta(p.category).color">{{ meta(p.category).icon }}</span>
                <span class="grow"><b>{{ p.name }}</b><br /><small class="muted">{{ meta(p.category).label }}</small></span>
                <a [href]="p.directionsUrl" target="_blank" rel="noopener" class="btn btn-sm">Directions</a>
              </div>
            } @empty {
              <p class="muted">Tap <app-icon name="heart" /> Save on any place in a trip to keep it here.</p>
            }
            <a routerLink="/trips" class="btn btn-sm">See my trips <app-icon name="arrow" /></a>
          </div>
        </div>
      } @else {
        <div class="empty"><span class="spinner"></span></div>
      }
    </div>
  `,
  styles: [`
    .hero {
      position: relative; overflow: hidden; display: flex; gap: 32px; align-items: flex-end; padding: 120px 32px 28px; margin-bottom: 20px;
      border-radius: var(--radius-lg); background: var(--glass); border: 1px solid var(--line); backdrop-filter: blur(14px);
    }
    .banner {
      position: absolute; inset: 0 0 auto 0; height: 170px; pointer-events: none;
      background:
        radial-gradient(70% 120% at 15% 0%, rgba(93,240,168,.35), transparent 60%),
        radial-gradient(70% 140% at 100% 0%, rgba(58,108,255,.5), transparent 60%),
        repeating-linear-gradient(0deg, rgba(150,175,230,.08) 0 1px, transparent 1px 26px),
        repeating-linear-gradient(90deg, rgba(150,175,230,.08) 0 1px, transparent 1px 26px),
        linear-gradient(180deg, #0b1430, transparent);
      -webkit-mask: linear-gradient(180deg, #000 55%, transparent); mask: linear-gradient(180deg, #000 55%, transparent);
    }
    .avatar-wrap { position: relative; display: flex; flex-direction: column; align-items: center; gap: 10px; width: 190px; text-align: center; flex: none; }
    .avatar {
      width: 156px; height: 156px; border-radius: 50%; display: grid; place-items: center; overflow: hidden; position: relative;
      font-size: 52px; font-weight: 800; color: var(--accent-ink); background: linear-gradient(160deg, var(--accent), #3a6cff);
      border: 4px solid #070b1a; box-shadow: 0 0 0 2px rgba(93,240,168,.45), 0 20px 50px -18px rgba(93,240,168,.5); transition: box-shadow .2s;
    }
    .avatar.drag { box-shadow: 0 0 0 3px var(--accent), 0 0 40px rgba(93,240,168,.6); }
    .avatar img { width: 100%; height: 100%; object-fit: cover; }
    .overlay { position: absolute; inset: 0; background: rgba(4,6,15,.55); display: grid; place-items: center; color: var(--accent); }
    .avatar-actions { display: flex; gap: 6px; }
    .avatar-wrap small { font-size: 12px; line-height: 1.45; }
    .who { position: relative; flex: 1; min-width: 0; }
    .who h1 { font-size: clamp(28px, 4vw, 38px); margin-bottom: 6px; }
    .meta-line { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; margin: 0; }
    .admin { color: var(--accent); }
    .bio { font-size: 16px; line-height: 1.6; margin: 14px 0; color: var(--ink); }
    .chips { margin-top: 12px; }
    .chip.static { cursor: default; text-transform: capitalize; }
    .stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-top: 20px; max-width: 560px; }
    .stats div { border-radius: 14px; padding: 12px 14px; display: flex; flex-direction: column; background: rgba(4,8,20,.5); border: 1px solid var(--line); }
    .stats b { font-size: 24px; font-weight: 800; background: linear-gradient(180deg, #fff, var(--accent)); -webkit-background-clip: text; background-clip: text; color: transparent; }
    .stats small { color: var(--muted); font-size: 12.5px; }
    .cols { display: grid; grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr); gap: 20px; align-items: start; }
    .form { display: flex; flex-direction: column; gap: 16px; }
    .card h2 { font-size: 20px; }
    .form .chip { text-transform: capitalize; }
    .side { display: flex; flex-direction: column; gap: 10px; align-items: flex-start; }
    .side > p { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
    .saved { width: 100%; display: flex; gap: 10px; align-items: center; padding: 10px 0; border-bottom: 1px solid var(--line); }
    .dot { width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center; color: #fff; flex: none; }
    @media (max-width: 820px) {
      .hero { flex-direction: column; align-items: center; text-align: center; padding: 70px 20px 24px; }
      .meta-line { justify-content: center; }
      .chips { justify-content: center; }
      .stats { margin-left: auto; margin-right: auto; grid-template-columns: repeat(2, minmax(0, 1fr)); }
      .cols { grid-template-columns: minmax(0, 1fr); }
    }
  `],
})
export class ProfilePage implements OnInit {
  protected api = inject(ApiService);
  private auth = inject(AuthService);
  private toast = inject(ToastService);
  user = signal<User | null>(null);
  saved = signal<Place[]>([]);
  currencies = signal(['ZAR', 'USD', 'EUR', 'GBP']);
  preview = signal<string | null>(null);
  uploading = signal(false);
  saving = signal(false);
  dragging = signal(false);
  interests = INTERESTS;
  meta = categoryMeta;
  form = { name: '', bio: '', homeCity: '', preferredCurrency: 'ZAR', travelStyle: '', favouriteInterests: [] as string[] };
  hasAvatar = computed(() => !!this.user()?.avatarUrl);

  ngOnInit(): void {
    this.api.me().subscribe({ next: u => this.setUser(u), error: e => this.toast.error(e) });
    this.api.savedPlaces().subscribe({ next: p => this.saved.set(p), error: () => undefined });
    this.api.meta().subscribe({ next: m => this.currencies.set(m.currencies), error: () => undefined });
  }

  private setUser(u: User): void {
    this.user.set(u);
    this.auth.user.set(u);
    this.form = {
      name: u.name, bio: u.bio ?? '', homeCity: u.homeCity ?? '', preferredCurrency: u.preferredCurrency,
      travelStyle: u.travelStyle ?? '', favouriteInterests: [...u.favouriteInterests],
    };
  }

  initials(name: string): string {
    return name.split(' ').filter(Boolean).slice(0, 2).map(p => p[0].toUpperCase()).join('');
  }

  since(iso: string): string {
    return new Date(iso).toLocaleDateString(undefined, { month: 'long', year: 'numeric' });
  }

  toggle(i: string): void {
    const list = this.form.favouriteInterests;
    this.form.favouriteInterests = list.includes(i) ? list.filter(x => x !== i) : [...list, i];
  }

  save(): void {
    this.saving.set(true);
    this.api.updateProfile({ ...this.form, travelStyle: this.form.travelStyle || null } as Partial<User>).subscribe({
      next: u => { this.setUser(u); this.saving.set(false); this.toast.success('Profile saved'); },
      error: e => { this.toast.error(e); this.saving.set(false); },
    });
  }

  onFile(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (file) this.upload(file);
  }

  onDrop(ev: DragEvent): void {
    ev.preventDefault();
    this.dragging.set(false);
    const file = ev.dataTransfer?.files?.[0];
    if (file) this.upload(file);
  }

  removeAvatar(): void {
    this.api.deleteAvatar().subscribe({ next: u => { this.preview.set(null); this.setUser(u); }, error: e => this.toast.error(e) });
  }

  private async upload(file: File): Promise<void> {
    if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type)) {
      this.toast.show('Please choose a PNG, JPEG or WebP image.', 'error');
      return;
    }
    this.uploading.set(true);
    let toSend: File = file;
    try {
      toSend = await squareResize(file, 512);
    } catch {
      // Fall back to the original file; the server still checks size and type.
    }
    if (toSend.size > MAX_BYTES) {
      this.uploading.set(false);
      this.toast.show('That image is over 2 MB. Try a smaller one.', 'error');
      return;
    }
    this.preview.set(URL.createObjectURL(toSend));
    this.api.uploadAvatar(toSend).subscribe({
      next: u => { this.setUser(u); this.uploading.set(false); this.toast.success('Profile picture updated'); },
      error: e => { this.preview.set(null); this.uploading.set(false); this.toast.error(e); },
    });
  }
}

/** Crops the image to a centred square and scales it down, so uploads are small and look good in a circle. */
async function squareResize(file: File, size: number): Promise<File> {
  const bitmap = await createImageBitmap(file);
  const side = Math.min(bitmap.width, bitmap.height);
  const target = Math.min(size, side);
  const canvas = document.createElement('canvas');
  canvas.width = target;
  canvas.height = target;
  const ctx = canvas.getContext('2d')!;
  ctx.drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, target, target);
  const blob = await new Promise<Blob | null>(r => canvas.toBlob(r, 'image/jpeg', 0.88));
  if (!blob) throw new Error('resize failed');
  return new File([blob], 'avatar.jpg', { type: 'image/jpeg' });
}
