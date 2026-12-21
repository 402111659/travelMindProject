import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { Trip } from '../core/models';
import { BudgetPanelComponent } from './budget-panel';

function trip(over: boolean): Trip {
  return {
    id: 1, title: 'Test', destination: 'Cape Town', center: [18.42, -33.92], startDate: null, endDate: null,
    durationDays: 2, totalBudget: 1000, currency: 'ZAR', status: 'PLANNED', interests: [], travelStyle: 'MODERATE',
    transport: 'DRIVING', pace: 'BALANCED', groupSize: 2, includeAccommodation: false, accommodation: null,
    aiSummary: null, generatedBy: null, days: [], ownerName: null, updatedAt: '',
    budget: {
      currency: 'ZAR', totalBudget: 1000, accommodation: 0, food: 400, activities: over ? 900 : 300, transport: 100,
      planned: over ? 1400 : 800, remaining: over ? -400 : 200, overBudget: over, estimatedItems: 1,
      warnings: over ? ['The plan is ZAR 400.00 over budget.'] : [],
    },
  };
}

describe('BudgetPanelComponent', () => {
  it('shows what is left when under budget', async () => {
    const fixture = TestBed.createComponent(BudgetPanelComponent);
    fixture.componentRef.setInput('trip', trip(false));
    await fixture.whenStable();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Left');
    expect(fixture.nativeElement.querySelector('.warn')).toBeNull();
  });

  it('warns and enables "fit to budget" when over budget', async () => {
    const fixture = TestBed.createComponent(BudgetPanelComponent);
    fixture.componentRef.setInput('trip', trip(true));
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Over by');
    expect(el.querySelector('.warn.danger')).not.toBeNull();
    const fit = Array.from(el.querySelectorAll('button')).find(b => b.textContent?.includes('Fit the plan'))!;
    expect(fit.disabled).toBe(false);
  });

  it('splits the bar into four categories', async () => {
    const fixture = TestBed.createComponent(BudgetPanelComponent);
    fixture.componentRef.setInput('trip', trip(false));
    await fixture.whenStable();
    expect(fixture.componentInstance.segments().map(s => s.key)).toEqual(['stay', 'food', 'act', 'tr']);
  });
});
