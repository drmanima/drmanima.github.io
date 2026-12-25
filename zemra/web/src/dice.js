// Throws new patterns that still sound like the genre: rhythm habits come from the song's own beat,
// melody notes from its chords and scale.
import { BARS, STEPS, TOTAL, SONGS, clonePatterns, scaleNotes, TRACKS } from './songs.js';

/** Small seeded random generator, so that the beat of the day is the same all day. */
export function seeded(seed) {
  let a = seed >>> 0;
  return () => { a = (a + 0x6d2b79f5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}

const pick = (r, list) => list[Math.floor(r() * list.length)];
const nearest = (notes, target, ok = () => true) => notes.filter(ok).reduce((b, n) => (Math.abs(n - target) < Math.abs(b - target) ? n : b), notes.find(ok) ?? notes[0]);

function drums(song, track, r) {
  const src = song.patterns[track], habit = Array.from({ length: STEPS }, (_, s) => { const v = Array.from({ length: BARS }, (_, b) => src[b * STEPS + s]).filter(Boolean); return { p: v.length / BARS, v }; });
  const bar = wild => habit.map(({ p, v }, s) => {
    const extra = track === 'snare' || song.genre === 'Deep House' && track === 'kick' ? 0.015 : s % 2 ? 0.05 : 0.10;
    const chance = p === 1 ? 1 - wild * (s % 4 ? 0.12 : 0.02) : p ? 0.18 + p * 0.55 : extra * (1 + wild);
    return r() < chance ? (v.length ? pick(r, v) : track === 'perc' ? 1 + Math.floor(r() * 3) : 1 + Math.floor(r() * 2)) : 0;
  });
  const a = bar(0.6), b = bar(1), fill = bar(1);
  if (track === 'hat') for (const s of [11, 13, 14, 15]) if (r() < 0.35) fill[s] = r() < 0.6 ? 4 : 5;
  if (track === 'snare') for (const s of [13, 14, 15]) if (r() < 0.4) fill[s] = 1 + Math.floor(r() * 2);
  if (track === 'kick' && !a[0]) a[0] = 3;
  return [...a, ...b, ...a, ...fill];
}

function bass(song, kick, r) {
  const out = Array(TOTAL).fill(0), notes = scaleNotes(song, 'bass');
  for (let b = 0; b < BARS; b++) {
    const root = Math.min(...song.patterns.bass.slice(b * STEPS, b * STEPS + STEPS).filter(Boolean).map(x => x.n)), pc = root % 12;
    const low = nearest(notes, root < 24 ? root + 12 : root, n => n % 12 === pc), high = low + 12 <= 40 ? low + 12 : low, fifth = nearest(notes, low + 7, n => n % 12 === (pc + 7) % 12);
    const at = [0];
    for (let s = 2; s < STEPS; s++) if (s - at.at(-1) >= 2 && r() < (kick[b * STEPS + s] ? 0.62 : s % 2 ? 0.08 : 0.16)) at.push(s);
    at.forEach((s, i) => { const end = at[i + 1] ?? STEPS; out[b * STEPS + s] = { n: s === 0 ? low : pick(r, [low, low, low, high, fifth]), l: Math.min(end - s, 6) }; });
  }
  return out;
}

const RHYTHMS = [[0, 3, 6, 8, 11, 14], [0, 3, 6, 7, 10, 12, 14], [0, 2, 4, 7, 10, 12], [0, 4, 6, 8, 12, 14], [0, 3, 6, 10, 12], [0, 2, 3, 6, 8, 10, 11, 14]];
function lead(song, r) {
  const notes = scaleNotes(song, 'lead'), out = Array(TOTAL).fill(0), own = Array.from({ length: BARS }, (_, b) => song.patterns.lead.slice(b * STEPS, b * STEPS + STEPS).flatMap((x, s) => (x ? [s] : [])));
  const cells = [...own, ...RHYTHMS], A = pick(r, cells), B = pick(r, cells);
  let shape = null, at = nearest(notes, 70 + Math.floor(r() * 7));
  for (let b = 0; b < BARS; b++) {
    const rhythm = b === 1 || b === 3 ? B : A, chord = song.chords[b].map(n => n % 12), steps = [];
    rhythm.forEach((s, i) => {
      const strong = s % 4 === 0 || i === 0, again = b === 2 && shape?.[i] !== undefined;
      let i0 = notes.indexOf(at);
      const move = again ? shape[i] : pick(r, [-2, -1, -1, 1, 1, 2, i % 3 ? 0 : 3]);
      i0 += move; if (i0 < 1 || i0 > notes.length - 2) i0 -= 2 * move;
      at = notes[Math.max(0, Math.min(notes.length - 1, i0))];
      if (strong) at = nearest(notes, at, n => chord.includes(n % 12));
      steps.push(move);
      out[b * STEPS + s] = { n: at, l: Math.min((rhythm[i + 1] ?? STEPS) - s, 6) };
    });
    if (b === 0) shape = steps;
  }
  return out;
}

export function throwTrack(song, patterns, track, r = Math.random) {
  return track === 'lead' ? lead(song, r) : track === 'bass' ? bass(song, patterns.kick, r) : drums(song, track, r);
}

/** A seventh song that is a different one every day. */
export function songOfTheDay(date) {
  const day = Math.floor((Date.UTC(date.getFullYear(), date.getMonth(), date.getDate())) / 864e5), r = seeded(day * 7919 + 13), world = day % SONGS.length, base = SONGS[world];
  const patterns = clonePatterns(base.patterns);
  for (const t of TRACKS) if (t !== 'snare' || r() < 0.5) patterns[t] = throwTrack(base, patterns, t, r);
  return {
    ...base, patterns, leadBreak: undefined, gift: false, daily: true, world, id: `tag-${day}`, bpm: base.bpm + Math.floor(r() * 5) - 2,
    title: ['Sonntag', 'Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag'][date.getDay()],
  };
}
