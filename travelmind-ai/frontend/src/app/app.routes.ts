import { Routes } from '@angular/router';
import { adminGuard, authGuard, guestGuard } from './core/guards';

export const routes: Routes = [
  { path: '', pathMatch: 'full', loadComponent: () => import('./pages/home/home').then(m => m.HomePage), canActivate: [guestGuard] },
  { path: 'login', loadComponent: () => import('./pages/auth/auth').then(m => m.AuthPage), canActivate: [guestGuard], data: { mode: 'login' } },
  { path: 'register', loadComponent: () => import('./pages/auth/auth').then(m => m.AuthPage), canActivate: [guestGuard], data: { mode: 'register' } },
  { path: 'trips', loadComponent: () => import('./pages/dashboard/dashboard').then(m => m.DashboardPage), canActivate: [authGuard] },
  { path: 'trips/new', loadComponent: () => import('./pages/new-trip/new-trip').then(m => m.NewTripPage), canActivate: [authGuard] },
  { path: 'trips/:id', loadComponent: () => import('./pages/workspace/workspace').then(m => m.WorkspacePage), canActivate: [authGuard] },
  { path: 'profile', loadComponent: () => import('./pages/profile/profile').then(m => m.ProfilePage), canActivate: [authGuard] },
  { path: 'admin', loadComponent: () => import('./pages/admin/admin').then(m => m.AdminPage), canActivate: [adminGuard] },
  { path: 'shared/:token', loadComponent: () => import('./pages/shared/shared').then(m => m.SharedPage) },
  { path: '**', redirectTo: '' },
];
