import { describe, expect, it } from 'vitest';
import { categoryMeta, costBadge, minutes, money, plural } from './format';

describe('format helpers', () => {
  it('formats minutes as hours and minutes', () => {
    expect(minutes(45)).toBe('45 min');
    expect(minutes(60)).toBe('1 h');
    expect(minutes(135)).toBe('2 h 15 min');
  });

  it('labels every cost source', () => {
    expect(costBadge('FREE').text).toBe('Free');
    expect(costBadge('ESTIMATE').text).toBe('Estimate');
    expect(costBadge('LISTED').text).toBe('Listed');
    expect(costBadge('USER').text).toBe('Your price');
  });

  it('formats money with the currency', () => {
    expect(money(250, 'ZAR')).toBe('R 250');
    expect(money(12000, 'ZAR')).toBe('R 12,000');
    expect(money(13.89, 'ZAR')).toBe('R 13.89');
    expect(money(-400, 'ZAR')).toBe('-R 400');
    expect(money(12.5, 'USD')).toBe('$12.50');
    expect(money(null, 'ZAR')).toBe('—');
  });

  it('uses singular and plural', () => {
    expect(plural(1, 'day')).toBe('1 day');
    expect(plural(3, 'day')).toBe('3 days');
  });

  it('falls back for unknown categories', () => {
    expect(categoryMeta('RESTAURANT').label).toBe('Restaurant');
    expect(categoryMeta('SOMETHING').label).toBe('SOMETHING');
  });
});
