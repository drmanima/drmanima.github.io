// A song as a flight: where the string runs, where its crystals hang, and what counts as a hit.
import { FORMS, STEPS, formBars, stepSeconds, stepTime } from './songs.js';

export const RATINGS = [[100, 'Monopol'], [90, 'U Bo Nami'], [75, 'Flakë'], [50, 'Gazi n’Fundo'], [0, 'Keq Fare']];
export const rate = percent => RATINGS.find(([min]) => percent >= min)[1];

const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
export const AREA = { x: 2.5, up: 2.3, down: -1.7 };
const REACH = { x: 0.72, y: 0.78 };

export function plan(song, patterns) {
  const barSec = stepSeconds(song.bpm) * STEPS, bars = formBars(song), total = bars * STEPS, pitch = Array(total).fill(null), notes = [], pillars = [];
  for (const s of FORMS[song.form]) {
    const solo = s.on.has('leadB'), tune = solo ? song.leadBreak ?? patterns.lead : patterns.lead;
    if (!solo && !s.on.has('lead')) continue;
    for (let bar = s.start; bar < s.start + s.bars; bar++) for (let step = 0; step < STEPS; step++) {
      const n = tune[(bar % 4) * STEPS + step];
      if (!n) continue;
      pitch[bar * STEPS + step] = n.n;
      notes.push({ t: bar * barSec + stepTime(step, song.bpm, song.swing), bar, step, at: bar * STEPS + step, long: n.l >= 5, state: 0, heard: false });
    }
  }
  // Height: the melody, rounded off so that a finger can follow it. Sideways: slow curves.
  const played = pitch.filter(p => p !== null), mid = played.length ? (Math.min(...played) + Math.max(...played)) / 2 : 72;
  let last = mid;
  const raw = pitch.map(p => (last = p ?? last) - mid), W = 4;
  const ys = raw.map((_, i) => {
    let sum = 0, w = 0;
    for (let k = -W; k <= W; k++) { const g = Math.exp(-k * k / 9), v = raw[clamp(i + k, 0, total - 1)]; sum += v * g; w += g; }
    return clamp(0.3 + sum / w * 0.24, AREA.down + 0.35, AREA.up - 0.35);
  });
  const xs = raw.map((_, i) => { const b = i / STEPS; return 1.15 * Math.sin(b * 2 * Math.PI / 2.9) * Math.min(1, b / 2) + 0.55 * Math.sin(b * 2 * Math.PI / 1.27 + 1) * Math.min(1, b / 2); });
  const spline = (a, f) => {
    const i = Math.floor(f), u = f - i, g = k => a[clamp(k, 0, total - 1)], p0 = g(i - 1), p1 = g(i), p2 = g(i + 1), p3 = g(i + 2);
    return p1 + 0.5 * u * (p2 - p0 + u * (2 * p0 - 5 * p1 + 4 * p2 - p3 + u * (3 * (p1 - p2) + p3 - p0)));
  };
  const path = t => { const f = clamp(t / barSec * STEPS, 0, total - 1); return { x: spline(xs, f), y: spline(ys, f) }; };
  for (const n of notes) Object.assign(n, path(n.t));
  for (const s of FORMS[song.form]) if (s.energy === 1) for (let bar = s.start + 1; bar < s.start + s.bars; bar++) {
    const t = (bar + 0.5) * barSec, p = path(t), side = bar % 2 ? 1 : -1;
    pillars.push({ t, x: p.x + side * 1.6, lean: side * 0.05, hit: false });
    if (bar % 4 === 3) pillars.push({ t, x: p.x - side * 1.6, lean: -side * 0.05, hit: false });
  }
  return { notes, pillars, path, barSec, length: bars * barSec };
}

export class Flight {
  constructor(song, patterns) {
    Object.assign(this, plan(song, patterns), { song, speed: 27, travel: 0, first: 0, x: 0, y: 0.3, vx: 0, vy: 0, tx: 0, ty: 0.3, open: 0, warp: 0, energy: 0.3, hits: 0, passed: 0, combo: 0, best: 0, crashes: 0 });
    this.index = new Map(this.notes.map(n => [n.at, n]));
  }

  steer(dx, dy) {
    this.tx = clamp(this.tx + dx, -AREA.x, AREA.x);
    this.ty = clamp(this.ty + dy, AREA.down, AREA.up);
  }

  near(n, more = 1) { return Math.abs(this.x - n.x) < REACH.x * more && Math.abs(this.y - n.y) < REACH.y * more; }

  /** Asked by the player shortly before a melody note sounds: only notes on course are heard. */
  gate = (bar, step) => {
    const n = this.index.get(bar * STEPS + step);
    if (!n) return 1;
    n.heard = this.near(n, 1.15);
    return n.heard ? 1 : 0;
  };

  /** Moves on to time t and reports what happened: [{hit|miss|crash}] */
  frame(dt, t, section) {
    const events = [];
    this.travel = t * this.speed;
    const ax = (this.tx - this.x) * 130 - this.vx * 20, ay = (this.ty - this.y) * 130 - this.vy * 20, k = Math.min(dt, 0.033);
    this.vx += ax * k; this.vy += ay * k; this.x += this.vx * k; this.y += this.vy * k;
    const drop = section?.energy === 1;
    this.open = drop ? 1 : 0; this.warp = drop ? 1 : 0; this.energy = section?.energy ?? 0.2;
    for (let i = this.first; i < this.notes.length; i++) {
      const n = this.notes[i];
      if (n.t > t) break;
      if (n.state === 0) {
        const hit = this.near(n, n.heard ? 1.4 : 1);
        n.state = hit ? 1 : 2;
        this.passed++;
        if (hit) { this.hits++; this.combo++; this.best = Math.max(this.best, this.combo); } else this.combo = 0;
        events.push({ type: hit ? 'hit' : 'miss', n });
      }
      if (n.t < t - 0.5) this.first = i + 1;
    }
    for (const p of this.pillars) if (!p.hit && Math.abs(p.t - t) < 0.03 && Math.abs(p.x - this.x) < 0.52) { p.hit = true; this.crashes++; this.combo = 0; events.push({ type: 'crash', p }); }
    return events;
  }

  get percent() { return this.passed ? Math.floor(this.hits / this.passed * 100) : 0; }
  get final() { return this.notes.length ? Math.floor(this.hits / this.notes.length * 100) : 0; }
}
