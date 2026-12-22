import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import {
  ActionResult, AdminStats, Directions, AdminUser, AuthResponse, ChatMessage, ChatResponse, CreateTripRequest, GeocodeResult,
  Meta, Place, Report, ShareLink, Trip, TripSummary, UpdatePreferences, User, Weather,
} from './models';

/** One place for every backend call. */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);
  private base = environment.apiUrl + '/api';

  /** Turns a backend-relative URL (like an avatar) into a full one. */
  url(path: string | null | undefined): string | null {
    if (!path) return null;
    return path.startsWith('http') ? path : environment.apiUrl + path;
  }

  // Auth and profile
  register(name: string, email: string, password: string): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${this.base}/auth/register`, { name, email, password });
  }
  login(email: string, password: string): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${this.base}/auth/login`, { email, password });
  }
  me(): Observable<User> {
    return this.http.get<User>(`${this.base}/me`);
  }
  updateProfile(body: Partial<User>): Observable<User> {
    return this.http.put<User>(`${this.base}/me`, body);
  }
  uploadAvatar(file: File): Observable<User> {
    const form = new FormData();
    form.append('file', file);
    return this.http.post<User>(`${this.base}/me/avatar`, form);
  }
  deleteAvatar(): Observable<User> {
    return this.http.delete<User>(`${this.base}/me/avatar`);
  }
  meta(): Observable<Meta> {
    return this.http.get<Meta>(`${this.base}/meta`);
  }

  // Places
  geocode(q: string): Observable<GeocodeResult[]> {
    return this.http.get<GeocodeResult[]>(`${this.base}/geocode`, { params: { q } });
  }
  searchPlaces(opts: {
    lat: number; lon: number; categories?: string[]; radiusKm?: number; q?: string; maxPrice?: number | null;
    currency?: string; style?: string;
  }): Observable<Place[]> {
    let params = new HttpParams().set('lat', opts.lat).set('lon', opts.lon);
    if (opts.categories?.length) params = params.set('categories', opts.categories.join(','));
    if (opts.radiusKm) params = params.set('radiusKm', opts.radiusKm);
    if (opts.q) params = params.set('q', opts.q);
    if (opts.maxPrice != null) params = params.set('maxPrice', opts.maxPrice);
    if (opts.currency) params = params.set('currency', opts.currency);
    if (opts.style) params = params.set('style', opts.style);
    return this.http.get<Place[]>(`${this.base}/places/search`, { params });
  }
  savedPlaces(): Observable<Place[]> {
    return this.http.get<Place[]>(`${this.base}/me/saved-places`);
  }
  savePlace(id: number): Observable<void> {
    return this.http.post<void>(`${this.base}/me/saved-places/${id}`, {});
  }
  unsavePlace(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/me/saved-places/${id}`);
  }

  // Trips
  trips(): Observable<TripSummary[]> {
    return this.http.get<TripSummary[]>(`${this.base}/trips`);
  }
  trip(id: number): Observable<Trip> {
    return this.http.get<Trip>(`${this.base}/trips/${id}`);
  }
  createTrip(body: CreateTripRequest): Observable<Trip> {
    return this.http.post<Trip>(`${this.base}/trips`, body);
  }
  deleteTrip(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/trips/${id}`);
  }
  updatePreferences(id: number, body: UpdatePreferences): Observable<Trip> {
    return this.http.patch<Trip>(`${this.base}/trips/${id}/preferences`, body);
  }
  generate(id: number): Observable<ActionResult> {
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/generate`, {});
  }
  regenerateDay(id: number, dayNumber: number): Observable<ActionResult> {
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/days/${dayNumber}/regenerate`, {});
  }
  rainPlan(id: number, dayNumber: number): Observable<ActionResult> {
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/days/${dayNumber}/rain-plan`, {});
  }
  optimise(id: number, day?: number): Observable<ActionResult> {
    const params: Record<string, number> = day ? { day } : {};
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/optimise`, {}, { params });
  }
  cheapen(id: number): Observable<ActionResult> {
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/cheapen`, {});
  }
  fitBudget(id: number): Observable<ActionResult> {
    return this.http.post<ActionResult>(`${this.base}/trips/${id}/fit-budget`, {});
  }
  addStop(id: number, dayId: number, placeId: number, position?: number): Observable<Trip> {
    return this.http.post<Trip>(`${this.base}/trips/${id}/days/${dayId}/stops`, { placeId, position });
  }
  reorder(id: number, dayId: number, stopIds: number[]): Observable<Trip> {
    return this.http.put<Trip>(`${this.base}/trips/${id}/days/${dayId}/order`, { stopIds });
  }
  removeStop(id: number, stopId: number): Observable<Trip> {
    return this.http.delete<Trip>(`${this.base}/trips/${id}/stops/${stopId}`);
  }
  updateStop(id: number, stopId: number, body: { visitMinutes?: number; notes?: string; userCostPerPerson?: number; clearUserCost?: boolean }): Observable<Trip> {
    return this.http.patch<Trip>(`${this.base}/trips/${id}/stops/${stopId}`, body);
  }
  moveStop(id: number, stopId: number, toDayId: number, position: number): Observable<Trip> {
    return this.http.post<Trip>(`${this.base}/trips/${id}/stops/${stopId}/move`, { toDayId, position });
  }
  replaceStop(id: number, stopId: number, placeId: number): Observable<Trip> {
    return this.http.post<Trip>(`${this.base}/trips/${id}/stops/${stopId}/replace`, { placeId });
  }
  alternatives(id: number, stopId: number, cheaperOnly: boolean): Observable<Place[]> {
    return this.http.get<Place[]>(`${this.base}/trips/${id}/stops/${stopId}/alternatives`, { params: { cheaperOnly } });
  }
  setAccommodation(id: number, placeId: number | null): Observable<Trip> {
    return this.http.put<Trip>(`${this.base}/trips/${id}/accommodation`, { placeId });
  }
  directions(from: { lat: number; lon: number }, to: { lat: number; lon: number }, mode: 'driving' | 'walking'): Observable<Directions> {
    return this.http.get<Directions>(`${this.base}/directions`, {
      params: { fromLat: from.lat, fromLon: from.lon, toLat: to.lat, toLon: to.lon, mode },
    });
  }
  weather(id: number): Observable<Weather> {
    return this.http.get<Weather>(`${this.base}/trips/${id}/weather`);
  }

  // Sharing
  share(id: number): Observable<ShareLink> {
    return this.http.post<ShareLink>(`${this.base}/trips/${id}/share`, {});
  }
  currentShare(id: number): Observable<ShareLink> {
    return this.http.get<ShareLink>(`${this.base}/trips/${id}/share`);
  }
  unshare(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/trips/${id}/share`);
  }
  shared(token: string): Observable<Trip> {
    return this.http.get<Trip>(`${this.base}/shared/${token}`);
  }
  report(token: string, reason: string): Observable<void> {
    return this.http.post<void>(`${this.base}/shared/${token}/report`, { reason });
  }

  // Assistant
  chat(tripId: number, message: string, history: ChatMessage[]): Observable<ChatResponse> {
    return this.http.post<ChatResponse>(`${this.base}/assistant/chat`, {
      tripId, message, history: history.slice(-10).map(m => ({ role: m.role, content: m.content })),
    });
  }

  // Admin
  adminStats(): Observable<AdminStats> {
    return this.http.get<AdminStats>(`${this.base}/admin/stats`);
  }
  adminUsers(): Observable<AdminUser[]> {
    return this.http.get<AdminUser[]>(`${this.base}/admin/users`);
  }
  adminUpdateUser(id: number, body: { role?: string; enabled?: boolean }): Observable<AdminUser> {
    return this.http.patch<AdminUser>(`${this.base}/admin/users/${id}`, body);
  }
  adminReports(): Observable<Report[]> {
    return this.http.get<Report[]>(`${this.base}/admin/reports`);
  }
  adminUpdateReport(id: number, body: { status?: string; removeShare?: boolean }): Observable<Report> {
    return this.http.patch<Report>(`${this.base}/admin/reports/${id}`, body);
  }
}
