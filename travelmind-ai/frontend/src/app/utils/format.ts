import { CostSource } from '../core/models';

export const CATEGORY_META: Record<string, { label: string; color: string; icon: string }> = {
  ATTRACTION: { label: 'Attraction', color: '#e8590c', icon: '★' },
  CULTURE: { label: 'Culture', color: '#7048e8', icon: '🏛' },
  NATURE: { label: 'Nature', color: '#2b8a3e', icon: '🌿' },
  BEACH: { label: 'Beach', color: '#1c7ed6', icon: '🏖' },
  RESTAURANT: { label: 'Restaurant', color: '#d6336c', icon: '🍽' },
  NIGHTLIFE: { label: 'Nightlife', color: '#5f3dc4', icon: '🍸' },
  SHOPPING: { label: 'Shopping', color: '#f59f00', icon: '🛍' },
  ADVENTURE: { label: 'Adventure', color: '#0ca678', icon: '🧗' },
  ACCOMMODATION: { label: 'Stay', color: '#343a40', icon: '🛏' },
};

export const DAY_COLORS = ['#1971c2', '#e8590c', '#2f9e44', '#9c36b5', '#c2255c', '#0c8599', '#f08c00', '#5c940d',
  '#3b5bdb', '#d9480f', '#087f5b', '#862e9c', '#a61e4d', '#1864ab'];

export function categoryMeta(cat: string) {
  return CATEGORY_META[cat] ?? { label: cat, color: '#495057', icon: '•' };
}

const SYMBOLS: Record<string, string> = {
  ZAR: 'R ', USD: '$', EUR: '€', GBP: '£', AUD: 'A$', CAD: 'C$', NAD: 'N$ ', BWP: 'P ', KES: 'KSh ', NGN: '₦', AED: 'AED ',
};

/** "R 1,250" for rand, "$12.50" for dollars: whole amounts from 100 up, cents below that. */
export function money(amount: number | null | undefined, currency: string): string {
  if (amount == null || Number.isNaN(amount)) return '—';
  const abs = Math.abs(amount);
  const digits = abs >= 100 || Number.isInteger(abs) ? 0 : 2;
  const num = new Intl.NumberFormat('en-US', { minimumFractionDigits: digits, maximumFractionDigits: digits }).format(abs);
  return (amount < 0 ? '-' : '') + (SYMBOLS[currency] ?? `${currency} `) + num;
}

/** "1 day", "3 days". */
export function plural(n: number, word: string, many = word + 's'): string {
  return `${n} ${n === 1 ? word : many}`;
}

export function costBadge(source: CostSource): { text: string; cls: string } {
  switch (source) {
    case 'FREE': return { text: 'Free', cls: 'badge-free' };
    case 'LISTED': return { text: 'Listed', cls: 'badge-listed' };
    case 'USER': return { text: 'Your price', cls: 'badge-user' };
    default: return { text: 'Estimate', cls: 'badge-estimate' };
  }
}

export function minutes(m: number | null | undefined): string {
  if (m == null) return '';
  const h = Math.floor(m / 60);
  const r = Math.round(m % 60);
  return h ? `${h} h${r ? ` ${r} min` : ''}` : `${r} min`;
}

export function dateLabel(iso: string | null): string {
  if (!iso) return '';
  return new Date(iso + 'T00:00:00').toLocaleDateString(undefined, { weekday: 'short', day: 'numeric', month: 'short' });
}
