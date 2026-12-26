// The six worlds: five are named after Dr Manima's songs and take only their genre from them.
// All beats here are new. A bar has 16 steps, a pattern 4 bars.
//
// Drums: one character per step. "-" nothing, "o" soft, "x" normal, "X" accent, "r" roll, "t" triplet.
// For "perc", o, x and X are the three sounds of the kit.
// Melodic tracks: [step, midi, length in steps] per bar.

export const BARS = 4, STEPS = 16, TOTAL = BARS * STEPS;
export const TRACKS = ['kick', 'snare', 'hat', 'perc', 'bass', 'lead'];
export const DRUMS = ['kick', 'snare', 'hat', 'perc'];

const drum = (...bars) => bars.join('').split('').map(c => '-oxXrt'.indexOf(c));
const tune = (...bars) => {
  const out = Array(TOTAL).fill(0);
  bars.forEach((bar, b) => bar.forEach(([s, n, l = 2]) => { out[b * STEPS + s] = { n, l }; }));
  return out;
};

export const SONGS = [
  {
    id: 'monopol', title: 'Monopol', genre: 'Afro Trap', bpm: 104, swing: 0.10, key: 5, scale: [0, 2, 3, 5, 7, 8, 10], leading: 4,
    kit: { kick: 'kick_afro', snare: 'clap', hat: 'shaker', perc: ['drum_low', 'rim', 'drum_high'] },
    bassSound: 'b808', leadSound: 'ciftelia', leadB: 'klarinet', chordSound: 'pad', chordRhythm: [[0, 16]],
    colors: { ground: '#070403', far: '#241206', main: '#f2b441', light: '#fff0c8', second: '#c9702a' },
    chords: [[53, 60, 63, 68], [53, 56, 61, 65], [51, 56, 60, 63], [52, 55, 60, 64]],
    patterns: {
      kick: drum('X------x--X-----', 'X------x--X---o-', 'X------x--X-----', 'X--x---x--X-x---'),
      snare: drum('----X-------X---', '----X-------X--o', '----X-------X---', '----X--o----X-xx'),
      hat: drum('xoXoxoXoxoXoxoXo', 'xoXoxoXoxoXoxoXo', 'xoXoxoXoxoXoxoXo', 'xoXoxoXoxoXoxoXr'),
      perc: drum('---x--x-o--x--x-', '---x--x-o--x-XX-', '---x--x-o--x--x-', '---x--x--X-XoXXo'),
      bass: tune([[0, 29, 5], [7, 29, 2], [10, 29, 5]], [[0, 37, 5], [7, 37, 2], [10, 25, 5]], [[0, 32, 5], [7, 32, 2], [10, 27, 5]], [[0, 24, 3], [3, 24, 3], [7, 36, 2], [10, 28, 4], [14, 31, 2]]),
      lead: tune(
        [[0, 72, 3], [3, 68, 3], [6, 70, 1], [7, 72, 3], [11, 73, 2], [13, 72, 1], [14, 70, 2]],
        [[0, 68, 3], [3, 65, 3], [6, 68, 1], [7, 70, 3], [10, 73, 2], [12, 72, 2], [14, 70, 2]],
        [[0, 72, 3], [3, 75, 3], [6, 72, 1], [7, 70, 3], [10, 72, 2], [12, 70, 2], [14, 68, 2]],
        [[0, 67, 2], [2, 68, 1], [3, 70, 3], [6, 67, 2], [8, 64, 2], [10, 67, 2], [12, 72, 2], [14, 73, 2]]),
    },
    leadBreak: tune([[0, 72, 7], [8, 73, 2], [10, 72, 2], [12, 70, 4]], [[0, 68, 8], [10, 65, 2], [12, 68, 4]], [[0, 75, 6], [6, 73, 2], [8, 72, 8]], [[0, 70, 4], [4, 68, 2], [6, 67, 6], [12, 64, 4]]),
    form: 'short',
  },
  {
    id: 'gazi', title: 'Gazi n’Fundo', genre: 'Trap', bpm: 140, swing: 0, key: 2, scale: [0, 2, 3, 5, 7, 8, 10], leading: 1,
    kit: { kick: 'kick_trap', snare: 'clap', hat: 'hat', perc: ['drum_slap', 'hat_open', 'rim'] },
    bassSound: 'b808', leadSound: 'bell', leadB: 'klarinet', chordSound: 'pad', chordRhythm: [[0, 16]],
    colors: { ground: '#070204', far: '#1b0508', main: '#ff3b30', light: '#ffd3a6', second: '#ff9a2e' },
    chords: [[50, 57, 62, 65], [50, 57, 62, 65], [46, 58, 62, 65], [49, 57, 61, 64]],
    patterns: {
      kick: drum('X------x--X-----', 'X--x------X---x-', 'X------x--X-----', 'X--x---x--X-x---'),
      snare: drum('--------X-------', '--------X-------', '--------X-------', '--------X----xx-'),
      hat: drum('x-x-x-x-x-x-x-xr', 'x-x-x-r-x-x-x-x-', 'x-x-x-x-x-x-t-x-', 'x-r-x-x-x-x-rrr-'),
      perc: drum('------------x---', '-----x--------x-', '------------x---', '-----x------x-x-'),
      bass: tune([[0, 26, 6], [7, 26, 2], [10, 26, 5]], [[0, 26, 3], [3, 26, 6], [10, 38, 3], [14, 29, 2]], [[0, 34, 6], [7, 34, 2], [10, 22, 5]], [[0, 33, 3], [3, 33, 3], [7, 33, 2], [10, 21, 2], [12, 25, 4]]),
      lead: tune(
        [[0, 74, 4], [4, 77, 2], [6, 76, 2], [8, 74, 4], [12, 69, 2], [14, 70, 2]],
        [[0, 69, 4], [4, 74, 2], [6, 76, 2], [8, 77, 4], [12, 76, 2], [14, 74, 2]],
        [[0, 77, 4], [4, 74, 2], [6, 70, 2], [8, 74, 4], [12, 77, 2], [14, 79, 2]],
        [[0, 76, 4], [4, 73, 2], [6, 69, 2], [8, 73, 4], [12, 76, 2], [14, 73, 2]]),
    },
    form: 'fast',
  },
  {
    id: 'flake', title: 'Flakë', genre: 'Reggaeton', bpm: 95, swing: 0, key: 9, scale: [0, 2, 3, 5, 7, 8, 10], leading: 8,
    kit: { kick: 'kick_dembow', snare: 'snare_dembow', hat: 'hat_soft', perc: ['drum_high', 'drum_slap', 'rim'] },
    bassSound: 'bhouse', leadSound: 'mallet', leadB: 'ciftelia', chordSound: 'rhodes', chordRhythm: [[0, 3], [3, 3], [6, 2], [8, 3], [11, 3], [14, 2]],
    colors: { ground: '#0c0308', far: '#2a0812', main: '#ff6a1f', light: '#ffe0b0', second: '#ff2d6f' },
    chords: [[57, 60, 64, 69], [53, 57, 60, 65], [53, 57, 62, 65], [52, 56, 59, 64]],
    patterns: {
      kick: drum('X---X---X---X---', 'X---X---X---X---', 'X---X---X---X---', 'X---X---X---X-x-'),
      snare: drum('---X--x----X--x-', '---X--x----X--x-', '---X--x----X--x-', '---X--x----X-xxx'),
      hat: drum('--x---x---x---x-', '--x---x---x---x-', '--x---x---x---x-', '--x---x---x-x-r-'),
      perc: drum('-------o--x----o', '-----o-o--x----o', '-------o--x----o', '-----o-o--x-x-xx'),
      bass: tune([[0, 33, 3], [6, 33, 2], [8, 33, 3], [14, 28, 2]], [[0, 29, 3], [6, 29, 2], [8, 29, 3], [14, 24, 2]], [[0, 26, 3], [6, 26, 2], [8, 38, 3], [14, 29, 2]], [[0, 28, 3], [6, 28, 2], [8, 28, 3], [12, 32, 2], [14, 35, 2]]),
      lead: tune(
        [[0, 76, 2], [2, 76, 1], [3, 77, 3], [6, 76, 2], [8, 74, 2], [10, 72, 1], [11, 74, 3], [14, 72, 2]],
        [[0, 72, 3], [3, 69, 3], [6, 72, 2], [8, 77, 2], [10, 76, 1], [11, 74, 3], [14, 72, 2]],
        [[0, 74, 2], [2, 74, 1], [3, 76, 3], [6, 74, 2], [8, 72, 2], [10, 71, 1], [11, 72, 3], [14, 74, 2]],
        [[0, 71, 3], [3, 68, 3], [6, 71, 2], [8, 76, 2], [10, 74, 1], [11, 72, 3], [14, 71, 2]]),
    },
    form: 'short',
  },
  {
    id: 'keq', title: 'Keq Fare', genre: 'Drill', bpm: 142, swing: 0, key: 0, scale: [0, 2, 3, 5, 7, 8, 10], leading: 11,
    kit: { kick: 'kick_trap', snare: 'snare_drill', hat: 'hat_soft', perc: ['rim', 'drum_slap', 'hat_open'] },
    bassSound: 'b808', leadSound: 'klarinet', leadB: 'bell', chordSound: 'pad', chordRhythm: [[0, 16]], glide: true,
    colors: { ground: '#03070b', far: '#0b1a26', main: '#a9d4ee', light: '#f2fbff', second: '#4d86ab' },
    chords: [[48, 60, 63, 67], [48, 60, 63, 67], [44, 60, 63, 68], [43, 59, 62, 67]],
    patterns: {
      kick: drum('X----x----x-----', 'X--x---x--x-----', 'X----x----x-----', 'X--x------x--x--'),
      snare: drum('--------X-------', '------------X---', '--------X-------', '------------X-xo'),
      hat: drum('x--x--x-x--x--x-', 'x--x--x-t--x--x-', 'x--x--x-x--x--x-', 'x--x--t-x--x-rrr'),
      perc: drum('---o------o-----', '------o--o----o-', '---o------o-----', '------o--o--o---'),
      bass: tune([[0, 24, 5], [5, 24, 4], [10, 36, 3], [13, 31, 3]], [[0, 24, 3], [3, 24, 4], [7, 27, 3], [10, 24, 6]], [[0, 32, 5], [5, 32, 4], [10, 20, 3], [13, 27, 3]], [[0, 31, 3], [3, 31, 6], [10, 23, 3], [13, 35, 3]]),
      lead: tune(
        [[0, 67, 6], [6, 68, 2], [8, 67, 3], [11, 63, 3], [14, 65, 2]],
        [[0, 67, 7], [8, 72, 3], [11, 71, 3], [14, 68, 2]],
        [[0, 68, 6], [6, 67, 2], [8, 72, 3], [11, 75, 3], [14, 74, 2]],
        [[0, 71, 6], [6, 74, 2], [8, 72, 3], [11, 71, 3], [14, 67, 2]]),
    },
    form: 'fast',
  },
  {
    id: 'nami', title: 'U Bo Nami', genre: 'EDM Trap', bpm: 150, swing: 0, key: 7, scale: [0, 2, 3, 5, 7, 8, 10], leading: 6,
    kit: { kick: 'kick_trap', snare: 'snare_big', hat: 'hat', perc: ['drum_high', 'drum_low', 'hat_open'] },
    bassSound: 'b808', leadSound: 'lead', leadB: 'bell', chordSound: 'pad', chordRhythm: [[0, 16]],
    colors: { ground: '#060312', far: '#160a34', main: '#9a6bff', light: '#e6fff8', second: '#22e6c3' },
    chords: [[55, 58, 62, 67], [51, 58, 63, 67], [53, 58, 62, 65], [54, 57, 62, 66]],
    patterns: {
      kick: drum('X-----x---X-----', 'X-----x---X--x--', 'X-----x---X-----', 'X-----x---X-x-x-'),
      snare: drum('--------X-------', '--------X-------', '--------X-------', '--------X-x-xxxx'),
      hat: drum('x-x-x-x-x-x-r-x-', 'x-x-x-r-x-x-x-xr', 'x-x-x-x-x-x-r-x-', 'x-r-x-r-x-------'),
      perc: drum('--x--x------x--x', '--x--x-------xx-', '--x--x------x--x', '--x--x--x-------'),
      bass: tune([[0, 31, 6], [6, 31, 4], [10, 31, 6]], [[0, 27, 6], [6, 27, 4], [10, 27, 6]], [[0, 34, 6], [6, 34, 4], [10, 22, 6]], [[0, 26, 6], [6, 26, 4], [10, 38, 3], [13, 30, 3]]),
      lead: tune(
        [[0, 74, 2], [3, 74, 2], [6, 75, 2], [8, 74, 2], [11, 70, 2], [14, 72, 2]],
        [[0, 70, 2], [3, 70, 2], [6, 72, 2], [8, 74, 2], [11, 75, 2], [14, 74, 2]],
        [[0, 74, 2], [3, 74, 2], [6, 77, 2], [8, 74, 2], [11, 72, 2], [14, 70, 2]],
        [[0, 69, 2], [3, 69, 2], [6, 72, 2], [8, 74, 2], [10, 78, 2], [12, 74, 2], [14, 69, 2]]),
    },
    form: 'fast',
  },
  {
    id: 'zemra', title: 'Zemra', genre: 'Deep House', bpm: 122, swing: 0.12, key: 9, scale: [0, 2, 3, 5, 7, 8, 10], leading: 8, gift: true,
    kit: { kick: 'kick_house', snare: 'clap', hat: 'hat_open', perc: ['shaker', ['shaker', 'drum_high'], ['shaker', 'drum_low']] },
    bassSound: 'bhouse', leadSound: 'ciftelia', leadB: 'klarinet', chordSound: 'rhodes', chordRhythm: [[0, 2], [3, 2], [6, 3], [11, 3]], padToo: true,
    colors: { ground: '#0a0714', far: '#2b1a3a', main: '#ff7f86', light: '#ffe9d2', second: '#ffb072' },
    chords: [[60, 64, 67, 71], [57, 60, 64, 67], [57, 60, 64, 65], [56, 59, 62, 65]],
    patterns: {
      kick: drum('X---X---X---X---', 'X---X---X---X---', 'X---X---X---X---', 'X---X---X---X-o-'),
      snare: drum('----x-------x---', '----x-------x--o', '----x-------x---', '----x--o----x-o-'),
      hat: drum('--x---x---x---x-', '--x---x---x---x-', '--x---x---x---x-', '--x---x---x---x-'),
      perc: drum('oooxooxoooXooxoo', 'oooxooxoooXoxxoo', 'oooxooxoooXooxoo', 'oooxooxoXoxxooXx'),
      bass: tune([[0, 33, 2], [3, 33, 2], [6, 33, 3], [10, 33, 2], [14, 28, 2]], [[0, 29, 2], [3, 29, 2], [6, 29, 3], [10, 29, 2], [14, 36, 2]], [[0, 26, 2], [3, 26, 2], [6, 38, 3], [10, 26, 2], [14, 29, 2]], [[0, 28, 2], [3, 28, 2], [6, 28, 3], [10, 28, 2], [12, 32, 2], [14, 35, 2]]),
      lead: tune(
        [[0, 76, 3], [3, 72, 3], [6, 71, 1], [7, 72, 3], [10, 76, 4], [14, 74, 2]],
        [[0, 72, 3], [3, 69, 3], [6, 72, 4], [10, 74, 2], [12, 76, 2], [14, 77, 2]],
        [[0, 77, 3], [3, 74, 3], [6, 72, 1], [7, 74, 3], [10, 77, 4], [14, 76, 2]],
        [[0, 74, 2], [2, 72, 1], [3, 71, 3], [6, 68, 4], [10, 71, 2], [12, 72, 2], [14, 74, 2]]),
    },
    leadBreak: tune([[0, 69, 7], [8, 71, 2], [10, 72, 6]], [[0, 76, 11], [12, 74, 4]], [[0, 74, 5], [6, 72, 2], [8, 74, 4], [12, 77, 4]], [[0, 76, 8], [8, 74, 2], [10, 71, 2], [12, 68, 4]]),
    form: 'long',
  },
];

// How a song unfolds. "on" lists the tracks that play, "chords" the harmony, "open" how far the
// filter over the music opens during the section (0 closed, 1 open).
const all = 'kick snare hat perc bass lead chords';
export const FORMS = {
  short: [
    { name: 'Intro', bars: 4, on: 'hat lead chords', open: [0.25, 0.7], energy: 0.25 },
    { name: 'Aufbau', bars: 4, on: 'kick hat perc lead chords', open: [0.5, 1], energy: 0.5, riser: true },
    { name: 'Drop', bars: 8, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Bridge', bars: 4, on: 'perc leadB chords', open: [0.6, 0.9], energy: 0.3, riser: true },
    { name: 'Drop', bars: 12, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Outro', bars: 4, on: 'perc bass lead chords', open: [0.9, 0.2], energy: 0.3 },
  ],
  fast: [
    { name: 'Intro', bars: 4, on: 'lead chords', open: [0.3, 0.7], energy: 0.25 },
    { name: 'Aufbau', bars: 4, on: 'hat perc lead chords', open: [0.6, 1], energy: 0.5, riser: true },
    { name: 'Drop', bars: 16, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Bridge', bars: 8, on: 'hat leadB chords', open: [0.5, 0.9], energy: 0.3, riser: true },
    { name: 'Drop', bars: 16, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Outro', bars: 4, on: 'bass lead chords', open: [0.9, 0.2], energy: 0.3 },
  ],
  long: [
    { name: 'Herzschlag', bars: 4, on: 'heart chords', open: [0.15, 0.5], energy: 0.15 },
    { name: 'Aufbau', bars: 8, on: 'kick perc chords lead', open: [0.35, 0.9], energy: 0.45, riser: true },
    { name: 'Drop', bars: 16, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Morgenlicht', bars: 8, on: 'heart leadB chords', open: [0.4, 0.9], energy: 0.25, riser: true },
    { name: 'Drop', bars: 20, on: all, open: [1, 1], energy: 1, hit: true },
    { name: 'Ausklang', bars: 8, on: 'kick perc bass chords leadB', open: [0.9, 0.25], energy: 0.35 },
  ],
};
for (const f of Object.values(FORMS)) {
  let bar = 0;
  for (const s of f) { s.on = new Set(s.on.split(' ')); s.start = bar; bar += s.bars; }
}
SONGS.forEach((s, i) => { s.world = i; });
export const formOf = song => song.tape?.form ?? FORMS[song.form];
export const dropBar = song => { const f = formOf(song); return (f.find(s => s.hit && s.energy === 1) ?? f.find(s => s.hit) ?? f[0]).start; };
export const formBars = song => formOf(song).reduce((n, s) => n + s.bars, 0);
export const sectionAt = (song, bar) => formOf(song).find(s => bar < s.start + s.bars) ?? null;

/**
 * A finished recording that takes the place of a song's beat. Its file and its chart (own/songs.json) are
 * not part of the public source: tools/pack.py puts them into the app.
 * Drums are one digit per step, melodic tracks a list of [step, midi, length], all over the whole song.
 */
export function readTape(raw) {
  let start = 0;
  const form = raw.form.map(s => { const o = { open: [1, 1], ...s, on: new Set(TRACKS), start }; start += s.bars; return o; });
  const patterns = {};
  for (const t of DRUMS) patterns[t] = Array.from({ length: start * STEPS }, (_, i) => +(raw[t]?.[i] ?? 0));
  for (const t of ['bass', 'lead']) { patterns[t] = Array(start * STEPS).fill(0); for (const [i, n, l] of raw[t] ?? []) patterns[t][i] = { n, l }; }
  return { file: raw.file, bpm: raw.bpm, zero: raw.zero, gain: raw.gain ?? 1, form, patterns };
}
/** Where a step sits in patterns of any length: four bars go round, a recording has its own for every bar. */
export const cell = (patterns, bar, step) => (bar % (patterns.kick.length / STEPS)) * STEPS + step;

export const stepSeconds = bpm => 60 / bpm / 4;
// When a step sounds, counted from the start of its bar's first step. Swing delays every second step.
export const stepTime = (step, bpm, swing) => (step + (step % 2 ? swing * 1.6 : 0)) * stepSeconds(bpm);

export const clonePatterns = p => Object.fromEntries(TRACKS.map(t => [t, p[t].map(x => (x && typeof x === 'object' ? { ...x } : x))]));

/** All notes the song's scale allows for a track, lowest first. */
export function scaleNotes(song, track) {
  const [lo, hi] = track === 'bass' ? [21, 40] : [62, 82];
  const pcs = new Set([...song.scale.map(d => (d + song.key) % 12), song.leading]);
  const out = [];
  for (let m = lo; m <= hi; m++) if (pcs.has(m % 12)) out.push(m);
  return out;
}
