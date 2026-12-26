// node --test web/test
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { SONGS, TRACKS, TOTAL, STEPS, cell, formBars, readTape, sectionAt, dropBar, scaleNotes, clonePatterns } from '../src/songs.js';
import { Flight, plan, rate, AREA } from '../src/flight.js';
import { seeded, songOfTheDay, throwTrack } from '../src/dice.js';
import { toMidi, toWav } from '../src/engine.js';
import { lines, greeting, spoken } from '../src/today.js';
import { chordLine, orders } from '../src/orders.js';

/** Flies a song. aim(t, flight) says where the finger is. */
function fly(song, aim) {
  const f = new Flight(song, song.patterns), dt = 1 / 60;
  let asked = 0;
  for (let t = -2; t < f.length + 0.5; t += dt) {
    while (asked < f.notes.length && f.notes[asked].t < t + 0.2) { f.gate(f.notes[asked].bar, f.notes[asked].step); asked++; }
    const p = aim(t, f);
    f.tx = p.x; f.ty = p.y;
    f.frame(dt, t, sectionAt(song, Math.max(0, Math.floor(t / f.barSec))));
  }
  return f;
}

test('every song can be flown perfectly, and not by doing nothing', () => {
  for (const s of SONGS) {
    const good = fly(s, (t, f) => f.path(t + 0.16)), lazy = fly(s, () => ({ x: 0, y: 0.3 }));
    assert.equal(good.final, 100, s.title); assert.equal(good.crashes, 0, s.title);
    assert.ok(lazy.final < 50, `${s.title}: ${lazy.final}`);
    assert.equal(good.passed, good.notes.length);
  }
});

test('a slower, less exact finger still gets most of it', () => {
  for (const s of SONGS) { const f = fly(s, (t, x) => { const p = x.path(t - 0.02); return { x: p.x + 0.2 * Math.sin(t * 5), y: p.y + 0.2 * Math.cos(t * 4) }; }); assert.ok(f.final >= 75, `${s.title}: ${f.final}`); }
});

test('the string stays inside the area the ship can reach', () => {
  for (const s of SONGS) for (const n of plan(s, s.patterns).notes) assert.ok(Math.abs(n.x) < AREA.x && n.y < AREA.up && n.y > AREA.down);
});

test('an empty melody does not break the flight', () => {
  const s = SONGS[0], p = clonePatterns(s.patterns);
  p.lead.fill(0);
  const f = new Flight({ ...s, leadBreak: undefined }, p);
  f.frame(0.016, 1, sectionAt(s, 0));
  assert.equal(f.final, 0); assert.equal(f.percent, 0);
});

test('ratings', () => { assert.deepEqual([100, 99, 90, 75, 50, 49, 0].map(rate), ['Monopol', 'U Bo Nami', 'U Bo Nami', 'Flakë', 'Gazi n’Fundo', 'Keq Fare', 'Keq Fare']); });

test('dice always give playable patterns in the right scale', () => {
  for (const s of SONGS) for (let k = 0; k < 60; k++) for (const t of TRACKS) {
    const p = throwTrack(s, s.patterns, t, seeded(k * 31 + 7));
    assert.equal(p.length, TOTAL);
    if (t === 'bass' || t === 'lead') {
      const ok = scaleNotes(s, t), used = p.filter(Boolean);
      assert.ok(used.length >= 4);
      for (const [i, n] of p.entries()) if (n) { assert.ok(ok.includes(n.n), `${s.title} ${t} ${n.n}`); assert.ok(n.l >= 1 && (i % STEPS) + n.l <= STEPS + 2); }
    } else { assert.ok(p.every(v => Number.isInteger(v) && v >= 0 && v <= 5)); assert.ok(p.some(Boolean), `${s.title} ${t}`); }
    if (t === 'perc') assert.ok(p.every(v => v <= 3));
  }
});

test('the beat of the day: same all day, different tomorrow, never empty', () => {
  const a = songOfTheDay(new Date(2026, 11, 26, 7)), b = songOfTheDay(new Date(2026, 11, 26, 23)), c = songOfTheDay(new Date(2026, 11, 27, 7));
  assert.deepEqual(a.patterns, b.patterns); assert.equal(a.title, 'Samstag'); assert.equal(c.title, 'Sonntag');
  assert.notDeepEqual(a.patterns, c.patterns);
  for (let d = 0; d < 400; d++) { const s = songOfTheDay(new Date(2026, 11, 26 + d)); assert.ok(s.patterns.kick.some(Boolean) && s.patterns.lead.some(Boolean) && new Flight(s, s.patterns).notes.length > 40); }
});

test('songs start their drop on a hit and end', () => { for (const s of SONGS) { assert.ok(sectionAt(s, dropBar(s)).hit); assert.equal(sectionAt(s, formBars(s)), null); } });

test('MIDI: right header, right number of tracks, all bytes legal', () => {
  for (const s of SONGS) {
    const m = toMidi(s, s.patterns), v = new DataView(m.buffer);
    assert.equal(new TextDecoder().decode(m.slice(0, 4)), 'MThd'); assert.equal(v.getUint16(10), 8);
    let at = 14, n = 0;
    while (at < m.length) { assert.equal(new TextDecoder().decode(m.slice(at, at + 4)), 'MTrk'); at += 8 + v.getUint32(at + 4); n++; }
    assert.equal(at, m.length); assert.equal(n, 8);
  }
});

test('WAV: header fits the data and loud parts are cut cleanly', () => {
  const ch = Float32Array.from([0, 0.5, -0.5, 2]), w = toWav({ length: 4, sampleRate: 48000, getChannelData: () => ch }, 0.9), v = new DataView(w.buffer);
  assert.equal(w.length, 44 + 16); assert.equal(v.getUint32(40, true), 16); assert.equal(v.getInt16(44 + 12, true), 32767);
});

test('today: only what is still to come', () => {
  const what = d => lines(d, { alarm: null }).map(l => l.what);
  assert.deepEqual(what(new Date('2026-12-26T07:00:00+01:00')), ['Red Kyber in Droid Tycoon', 'Neujahr', 'Bayern gegen Borussia Mönchengladbach']);
  assert.deepEqual(what(new Date('2027-01-01T09:00:00+01:00')), ['Gëzuar Vitin e Ri', 'Bayern gegen Borussia Mönchengladbach']);
  assert.deepEqual(what(new Date('2027-01-10T09:00:00+01:00')), ['Bayern gegen Bayer Leverkusen']);
  assert.deepEqual(what(new Date('2027-03-01T09:00:00+01:00')), []);
  const now = new Date(2026, 11, 26, 6), withAlarm = lines(now, { alarm: +new Date(2026, 11, 26, 7, 30) });
  assert.equal(withAlarm[0].when, '07:30');
  assert.equal(greeting(now), 'Guten Morgen'); assert.match(spoken(now, withAlarm), /^Guten Morgen, Dr Manima\. Heute ist Samstag/);
});

test('chords and orders read well', () => {
  assert.deepEqual(SONGS.map(chordLine), ['Fm7, Db, Ab, C', 'Dm, Dm, Bb, A', 'Am, F, Dm, E', 'Cm, Cm, Ab, G', 'Gm, Eb, Bb, D', 'Am9, Fmaj9, Dm9, E7b9']);
  for (const s of SONGS) for (const [t, o] of orders(s)) { assert.ok(t && o.length > 40 && !/undefined|NaN/.test(o)); }
});

test('a recording brings its own length, sections and melody', () => {
  for (const [id, raw] of Object.entries(JSON.parse(readFileSync(new URL('../../tools/test-song/songs.json', import.meta.url))))) {
    const tape = readTape(raw), base = SONGS.find(s => s.id === id), s = { ...base, tape, bpm: tape.bpm, swing: 0, patterns: tape.patterns }, bars = formBars(s);
    assert.equal(tape.patterns.kick.length, bars * STEPS);
    assert.equal(sectionAt(s, bars), null); assert.ok(sectionAt(s, dropBar(s)).hit);
    assert.equal(cell(tape.patterns, bars - 1, 3), (bars - 1) * STEPS + 3); assert.equal(cell(base.patterns, 5, 3), STEPS + 3);
    const good = fly(s, (t, f) => f.path(t + 0.16));
    assert.equal(good.notes.length, raw.lead.length); assert.equal(good.final, 100); assert.equal(good.crashes, 0);
    assert.equal(formBars({ ...s, tape: null }), 36, 'the beat keeps its own form');
  }
});
