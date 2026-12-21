import { jsPDF } from 'jspdf';
import { Trip } from '../core/models';
import { categoryMeta, dateLabel, minutes, plural } from './format';

/** Builds a printable itinerary. jsPDF's built-in fonts only cover Latin-1, so amounts use the currency code. */
export function exportTripPdf(trip: Trip): void {
  const doc = new jsPDF({ unit: 'pt', format: 'a4' });
  const left = 48;
  const width = doc.internal.pageSize.getWidth() - left * 2;
  let y = 56;
  const cur = trip.currency;
  const amount = (v: number | null | undefined) => (v == null ? '-' : `${cur} ${v.toFixed(2)}`);

  const ensure = (h: number) => {
    if (y + h > doc.internal.pageSize.getHeight() - 48) {
      doc.addPage();
      y = 56;
    }
  };
  const text = (s: string, size = 10, style: 'normal' | 'bold' = 'normal', color: [number, number, number] = [30, 36, 51]) => {
    doc.setFont('helvetica', style);
    doc.setFontSize(size);
    doc.setTextColor(...color);
    const lines = doc.splitTextToSize(latin1(s), width);
    ensure(lines.length * size * 1.35);
    doc.text(lines, left, y);
    y += lines.length * size * 1.35;
  };

  text(trip.title, 20, 'bold', [37, 99, 235]);
  text(`${trip.destination}  |  ${plural(trip.durationDays, 'day')}  |  ${plural(trip.groupSize, 'traveller')}` +
    (trip.startDate ? `  |  ${trip.startDate} to ${trip.endDate}` : ''), 10, 'normal', [107, 115, 133]);
  y += 6;
  if (trip.aiSummary) text(trip.aiSummary, 10);
  if (trip.accommodation) text(`Staying at: ${trip.accommodation.name}${trip.accommodation.address ? ', ' + trip.accommodation.address : ''}`, 10, 'bold');
  y += 8;

  const b = trip.budget;
  text('Budget', 13, 'bold');
  text(`Total ${amount(b.totalBudget)}   Planned ${amount(b.planned)}   ${b.overBudget ? 'Over by ' + amount(-b.remaining) : 'Left ' + amount(b.remaining)}`);
  text(`Stay ${amount(b.accommodation)}   Food ${amount(b.food)}   Activities ${amount(b.activities)}   Transport ${amount(b.transport)}`, 9, 'normal', [107, 115, 133]);
  y += 10;

  for (const d of trip.days) {
    ensure(40);
    doc.setDrawColor(227, 231, 239);
    doc.line(left, y - 4, left + width, y - 4);
    y += 8;
    text(`Day ${d.dayNumber}${d.date ? ' - ' + dateLabel(d.date) : ''}: ${d.theme ?? ''}`, 13, 'bold');
    if (d.route && d.route.distanceKm > 0) {
      text(`${d.route.distanceKm} km, about ${minutes(d.route.durationMinutes)} of travel${d.route.source === 'estimate' ? ' (estimate)' : ''}`, 9, 'normal', [107, 115, 133]);
    }
    d.stops.forEach((s, i) => {
      const cost = s.cost.source === 'FREE' ? 'Free' : s.cost.amountPerPerson ? `${amount(s.cost.amountPerPerson)} pp (${s.cost.label.toLowerCase()})` : 'Cost unknown';
      if (s.travelFromPrevious && s.travelFromPrevious.distanceKm > 0) {
        text(`      then ${minutes(s.travelFromPrevious.durationMinutes)} / ${s.travelFromPrevious.distanceKm} km`, 8, 'normal', [140, 146, 160]);
      }
      text(`${s.arrival}  ${i + 1}. ${s.place.name}  [${categoryMeta(s.place.category).label}]`, 11, 'bold');
      const details = [cost, s.place.openingHours ? `Hours: ${s.place.openingHours}` : null, s.place.address, s.notes ? `Note: ${s.notes}` : null]
        .filter(Boolean).join('  |  ');
      text(`      ${details}`, 9, 'normal', [80, 86, 100]);
    });
    y += 6;
  }

  y += 10;
  text('Costs marked as estimates are typical prices, not confirmed prices. Check opening hours and prices before you go. ' +
    'Map data (c) OpenStreetMap contributors.', 8, 'normal', [140, 146, 160]);
  doc.save(`${trip.title.replace(/[^\w\- ]+/g, '').trim() || 'trip'}.pdf`);
}

function latin1(s: string): string {
  return s.replace(/[\u2018\u2019]/g, "'").replace(/[\u201C\u201D]/g, '"').replace(/[\u2013\u2014]/g, '-').replace(/[^\x00-\xFF]/g, '');
}
