// What is on today. Fixed dates, because the app never goes online. Each line disappears once it is over.
const DAY = 864e5;
const MATCHES = [
  ['2027-01-09T18:30:00+01:00', 'Borussia Mönchengladbach', 'auswärts'],
  ['2027-01-13T20:30:00+01:00', 'Bayer Leverkusen', 'zu Hause'],
  ['2027-01-16T18:30:00+01:00', 'Eintracht Frankfurt', 'auswärts'],
];
const midnight = d => new Date(d.getFullYear(), d.getMonth(), d.getDate());
export const daysUntil = (now, then) => Math.round((midnight(then) - midnight(now)) / DAY);
const inDays = n => (n === 0 ? 'heute' : n === 1 ? 'morgen' : `in ${n} Tagen`);
const clock = d => d.toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });

export function lines(now, { alarm } = {}, records = []) {
  const out = [], next = MATCHES.map(([t, ...r]) => [new Date(t), ...r]).find(([t]) => +t + 2 * 36e5 > +now);
  if (alarm && alarm > +now && alarm - now < 7 * DAY) { const a = new Date(alarm), n = daysUntil(now, a); out.push({ when: clock(a), what: 'Wecker', more: n === 0 ? 'heute' : n === 1 ? 'morgen' : a.toLocaleDateString('de-DE', { weekday: 'long' }) }); }
  const kyber = daysUntil(now, new Date(2026, 11, 26));
  if (kyber >= -1 && kyber <= 2) out.push({ when: kyber < 0 ? 'seit gestern' : inDays(kyber), what: 'Red Kyber in Droid Tycoon', more: 'Laut einem einzigen Guide, nicht bestätigt.' });
  if (next) { const n = daysUntil(now, next[0]); out.push({ when: inDays(n), what: `Bayern gegen ${next[1]}`, more: `${next[0].toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' })}, ${clock(next[0])} Uhr, ${next[2]}` }); }
  const year = daysUntil(now, new Date(2027, 0, 1));
  if (year > 0 && year < 20) out.push({ when: inDays(year), what: 'Neujahr', more: 'Silvester ist am Donnerstag.' });
  if (year === 0) out.push({ when: 'heute', what: 'Gëzuar Vitin e Ri', more: 'Frohes neues Jahr, Dr Manima.' });
  if (records.length) { const [t, p] = records.reduce((a, b) => (b[1] > a[1] ? b : a)); out.push({ when: `${p} %`, what: `Dein bester Flug: ${t}`, more: records.length < 6 ? `${6 - records.length} von 6 Songs noch nicht geflogen.` : 'Alle sechs Songs geflogen.' }); }
  return out;
}

export const greeting = now => { const h = now.getHours(); return h >= 4 && h < 11 ? 'Guten Morgen' : h >= 11 && h < 18 ? 'Guten Tag' : 'Guten Abend'; };
export const spoken = (now, list) => [`${greeting(now)}, Dr Manima. Heute ist ${now.toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' })}.`, ...list.map(l => `${l.what}: ${l.when}. ${l.more}`)].join(' ');
