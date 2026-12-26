import { SONGS, TRACKS, DRUMS, STEPS, TOTAL, cell, clonePatterns, readTape, scaleNotes, sectionAt, dropBar } from './songs.js';
import { Engine, Player, loadSounds, renderSong, toWav, toMidi } from './engine.js';
import { createStage } from './scene.js';
import { Flight, rate } from './flight.js';
import { throwTrack, songOfTheDay } from './dice.js';
import { orders, noteName, keyName } from './orders.js';
import { lines, greeting, spoken } from './today.js';
import * as native from './native.js';

const $ = id => document.getElementById(id), body = document.body, root = document.documentElement.style;
const el = (tag, props = {}, ...kids) => { const n = Object.assign(document.createElement(tag), props); n.append(...kids); return n; };
const query = new URLSearchParams(location.search), calm = matchMedia('(prefers-reduced-motion: reduce)').matches;

// ── Memory ────────────────────────────────────────────────────────────────────────────────────
const store = { seen: false, last: 5, edits: {}, best: {}, tips: {} };
try { Object.assign(store, JSON.parse(localStorage.zemra ?? '{}')); } catch { /* starts fresh */ }
const remember = () => { try { localStorage.zemra = JSON.stringify(store); } catch { /* memory full or blocked: the app still works */ } };

const songs = [...SONGS, songOfTheDay(new Date())];
for (const id of Object.keys(store.edits)) if (id.startsWith('tag-') && !songs.some(s => s.id === id)) delete store.edits[id];
// Finished recordings that were packed into the app take the place of their beat
const own = fetch('own/songs.json').then(r => (r.ok ? r.json() : {})).catch(() => ({})).then(list => { for (const s of songs) if (list[s.id]) s.tape = readTape(list[s.id]); });
let index = Math.min(store.last, songs.length - 1), song, patterns, live = null;   // song and patterns: the beat, live: the recording

function load(i) {
  index = i;
  const base = songs[i], edit = store.edits[base.id];
  song = { ...base, tape: null, bpm: edit?.bpm ?? base.bpm };
  live = base.tape ? { ...base, bpm: base.tape.bpm, swing: 0 } : null;
  patterns = clonePatterns(edit?.patterns ?? base.patterns);
  store.last = i;
  if (live) fetchTape(live.tape).catch(() => {});
}
/** What is heard outside the beat editor. */
const onAir = () => (live ? [live, live.tape.patterns] : [song, patterns]);
const bestKey = s => (s.tape ? `${s.id}-original` : s.id);

// A decoded recording takes about 80 MB, so only one is kept at a time.
let held = null;
function fetchTape(tape) {
  if (held?.tape === tape) return held.done;
  if (held) held.tape.buffer = null;
  const mine = held = { tape };
  mine.done = fetch(`own/${tape.file}`).then(r => { if (!r.ok) throw new Error(`${tape.file}: ${r.status}`); return r.arrayBuffer(); }).then(b => ctx.decodeAudioData(b)).then(b => { if (held === mine) tape.buffer = b; });
  mine.done.catch(e => { console.warn(e); if (held === mine) held = null; });
  return mine.done;
}

// ── Stage and sound ───────────────────────────────────────────────────────────────────────────
let stage;
try { stage = createStage($('gl'), songs); } catch (e) {
  console.warn(e);
  $('ask').textContent = 'Hier fehlt 3D. Aktualisiere „Android System WebView“ im Play Store und öffne Zemra neu.';
  throw e;
}
const st = stage.st;
st.calm = calm;
if (query.has('q')) { st.quality = +query.get('q'); st.fixed = true; stage.resize(); }

const ctx = new AudioContext({ latencyHint: 'balanced' });
let engine, player, sounds, ready = false;
const loading = loadSounds(ctx, 'snd/').then(s => {
  sounds = s; engine = new Engine(ctx, s); player = new Player(engine); ready = true;
});
loading.catch(e => { console.warn(e); toast('Die Klänge konnten nicht geladen werden. Starte Zemra bitte neu.'); });

let swipe = null, mode = 'dark', flight = null, script = null, clock = 0, lastStep = null, idle = 0.6;
function setMode(m) {
  swipe = null;
  mode = m;
  body.dataset.mode = m;
  st.mode = { result: 'home' }[m] ?? m;
  st.bright = m === 'result' ? 0.55 : 1;
  native.keepOn(m === 'fly' || m === 'build');
}

let turn = 0, waiting = false;
async function play(options = {}) {
  const mine = ++turn, [s, p] = options.mode === 'loop' ? [song, patterns] : onAir();
  ctx.resume(); native.focus(true); lastStep = null;
  if (s.tape && !s.tape.buffer) {
    player.stop(); waiting = true;
    if (mode === 'home') hint(`${s.title} lädt noch.`);
    try { await fetchTape(s.tape); } catch { if (mine === turn) { waiting = false; toast(`${s.title} konnte nicht geladen werden. Starte Zemra bitte neu.`); hint(''); if (flight) endFlight(); } return; }
    if (mine !== turn) return;
    if (mode === 'home') hint('');
  }
  waiting = false;
  player.start(s, p, options); clock = player.time();
}
const stop = () => { turn++; waiting = false; player?.stop(); native.focus(false); lastStep = null; };

/** The song position for the picture: follows the sound, but without its small jumps. */
function heard(dt) {
  const t = player.time();
  clock += dt;
  clock += Math.abs(t - clock) > 0.12 ? t - clock : (t - clock) * Math.min(1, dt * 5);
  return clock;
}

function onStep(bar, step, section) {
  const { song, patterns } = player, i = cell(patterns, bar, step);
  if (section.on.has('heart') && step % 8 === 0) st.beat = 0.85;
  TRACKS.forEach((t, r) => {
    const v = t === 'lead' && section.on.has('leadB') ? (song.leadBreak ?? patterns.lead)[i] : patterns[t][i];
    if (!v || !(section.on.has(t) || (t === 'lead' && section.on.has('leadB')))) return;
    stage.hit(r, step);
    if (t === 'kick') { st.beat = Math.max(st.beat, v === 1 ? 0.45 : 1); if (section.hit && mode !== 'build') st.shake = Math.max(st.shake, 0.18); }
    if (t === 'snare') st.snare = 1;
  });
  if (section.hit && bar === section.start && step === 0) { st.shake = 1; st.beat = 1.5; native.vibrate(60); }
  script?.(bar, step);
}

// ── Letters that fill the line and move with the beat ─────────────────────────────────────────
// Thin and wide at rest, heavy and narrow on the kick: the line stays full while the letters move.
const fits = new Map(), REST = 520, KICK = 900;
function fit(holder, text) {
  const span = holder.firstElementChild, room = holder.clientWidth * 0.985;
  holder.style.removeProperty('--size');
  span.textContent = text;
  const big = parseFloat(getComputedStyle(span).fontSize), wide = (w, g) => { span.style.fontVariationSettings = `"wdth" ${w}, "wght" ${g}`; return span.offsetWidth; };
  const tight = wide(50, KICK);
  if (tight > room) holder.style.setProperty('--size', `${big * room / tight}px`);
  const best = g => { let lo = 50, hi = 150; while (hi - lo > 0.5) { const m = (lo + hi) / 2; if (wide(m, g) > room) hi = m; else lo = m; } return lo; };
  const f = { rest: best(REST), kick: best(KICK), now: '' };
  fits.set(holder, f);
  wide(f.rest, REST);
}
function breathe(holder) {
  const f = fits.get(holder);
  if (!f || calm) return;
  const b = Math.min(1, st.beat), to = `"wdth" ${(f.rest + (f.kick - f.rest) * b).toFixed(1)}, "wght" ${Math.round(REST + b * (KICK - REST))}`;
  if (to !== f.now) { f.now = to; holder.firstElementChild.style.fontVariationSettings = to; }
}

// ── Home ──────────────────────────────────────────────────────────────────────────────────────
function paint(instant) {
  for (const [k, v] of Object.entries(song.colors)) root.setProperty(`--${k}`, v);
  stage.setSong(song, instant);
  fit($('title'), song.title);
  const own = store.edits[song.id] ? ', dein Beat' : '';
  $('about').textContent = live ? `Dein Original: ${song.genre}, ${Math.round(live.bpm)} BPM` : song.daily ? `Beat des Tages: ${song.genre}, ${song.bpm} BPM${own}` : song.gift ? `Dein sechster Song: ${song.genre}, ${song.bpm} BPM${own}` : `${song.genre}, ${song.bpm} BPM${own}`;
  [...$('pages').children].forEach((b, i) => b.setAttribute('aria-selected', i === index));
}
function go(i) {
  i = (i + songs.length) % songs.length;
  if (i === index) return;
  const on = player?.playing || waiting;
  load(i); remember(); paint();
  native.vibrate(12);
  if (store.tips.heart) hint('');
  if (on) play({ fromBar: dropBar(onAir()[0]) });
}
const hint = text => { $('hint').textContent = text; };
function toggle() {
  if (!ready) { hint('Die Klänge laden noch.'); return; }
  if (player.playing) { stop(); hint('Tipp aufs Herz.'); return; }
  store.tips.heart = true; remember();
  hint(store.tips.swipe ? '' : 'Wisch zum nächsten Song.');
  native.vibrate(20);
  play(mode === 'build' ? { mode: 'loop' } : { fromBar: dropBar(onAir()[0]) });
}
songs.forEach((s, i) => {
  const b = el('button', { ariaLabel: s.title });
  b.setAttribute('role', 'tab'); b.style.setProperty('--c', s.colors.main);
  b.onclick = () => go(i);
  $('pages').append(b);
});

addEventListener('pointerdown', e => {
  if (swipe) return;                                       // a second finger changes nothing
  if (mode === 'home' && !body.dataset.sheet && !e.target.closest('.row, header, #pages')) swipe = { id: e.pointerId, x: e.clientX, y: e.clientY, dx: 0, heart: e.target.id === 'heart' };
  if (mode === 'fly' && !body.dataset.paused && !e.target.closest('button')) swipe = { id: e.pointerId, x: e.clientX, y: e.clientY };
});
addEventListener('pointermove', e => {
  if (swipe?.id !== e.pointerId) return;
  const dx = e.clientX - swipe.x, dy = e.clientY - swipe.y;
  if (mode === 'fly') { const k = 5.6 / st.width; flight.steer(dx * k, -dy * k); swipe.x = e.clientX; swipe.y = e.clientY; return; }
  swipe.dx = dx; swipe.dy = dy;
  st.yawTo = dx * 0.006;
});
const release = e => {
  if (swipe?.id !== e.pointerId) return;
  const { dx = 0, dy = 0, heart } = swipe;
  swipe = null; st.yawTo = 0;
  if (mode !== 'home' || e.type === 'pointercancel') return;
  if (Math.abs(dx) > 44 && Math.abs(dx) > Math.abs(dy)) { store.tips.swipe = true; hint(''); go(index + (dx < 0 ? 1 : -1)); } else if (heart && Math.hypot(dx, dy) < 12) toggle();
};
addEventListener('pointerup', release);
addEventListener('pointercancel', release);
$('heart').onclick = e => { if (e.detail === 0) toggle(); };            // keyboard and TalkBack
addEventListener('keydown', e => { if (mode === 'home' && !body.dataset.sheet) { if (e.key === 'ArrowRight') go(index + 1); if (e.key === 'ArrowLeft') go(index - 1); } });
addEventListener('contextmenu', e => { if (e.target.tagName !== 'TEXTAREA') e.preventDefault(); });

// ── First start ───────────────────────────────────────────────────────────────────────────────
const say = text => { const s = $('say'); s.classList.remove('on'); if (text) setTimeout(() => { s.textContent = text; s.classList.add('on'); }, s.textContent ? 260 : 0); };
const LINES = [
  [0, 2, () => `${greeting(new Date())}, Dr Manima.`],
  [2, 0, () => 'Du hast geschlafen. Ich nicht.'],
  [4, 0, () => 'Fünf Songs sind von dir. Jeder hat jetzt seine eigene Welt.'],
  [6, 8, () => 'Und einen neuen Beat, den du mit dem Finger umbauen kannst.'],
  [9, 0, () => 'Heute Nacht kam ein sechster dazu.'],
  [10, 12, () => 'Er heißt Zemra. Das Herz.'],
];
async function firstStart() {
  setMode('dark');
  load(5); paint(true);
  await loading;
  await ctx.resume().catch(() => {});
  $('ask').textContent = 'Leg den Finger auf und halt ihn.';
  const core = $('core');
  let down = false, done = false, before = performance.now();
  core.onpointerdown = e => { down = true; ctx.resume(); core.setPointerCapture?.(e.pointerId); native.vibrate(25); };
  core.onpointerup = core.onpointercancel = () => { down = false; };
  core.onkeydown = e => { if (e.key === 'Enter' || e.key === ' ') down = true; };
  core.onkeyup = () => { down = false; };
  let tick = 0;
  await new Promise(finish => {
    const loop = now => {
      const dt = Math.min(0.4, (now - before) / 1000);       // real time, also on a slow phone
      before = now;
      st.hold = Math.max(0, Math.min(1, st.hold + (down ? dt / 1.9 : -dt * 1.6)));
      const n = Math.floor(st.hold * 16);
      if (down && n !== tick) { native.vibrate(6 + n); if (ctx.state === 'running') engine.hit('rim', ctx.currentTime, 0.12 + n * 0.012, engine.master, { rate: 0.7 + n * 0.05, room: 0.5 }); }
      tick = n;
      if (st.hold >= 1 && !done) { done = true; finish(); return; }
      requestAnimationFrame(loop);
    };
    requestAnimationFrame(loop);
  });
  core.onpointerdown = core.onpointerup = core.onpointercancel = null;
  $('boot').classList.add('told');
  $('ask').textContent = 'Antippen zum Überspringen';
  engine.hit('impact', ctx.currentTime, 0.9, engine.master, { room: 0.5 });
  native.vibrate(70, 50, 140);
  st.mode = 'home'; st.bright = 0.16; st.beat = 1.6; st.shake = 1; st.hold = 0;
  native.keepOn(true);
  let next = 0;
  const skip = () => { if (script && player.time() > 0.6) { native.hush(); play({ fromBar: dropBar(song) }); } };
  const reveal = () => {
    script = null; removeEventListener('pointerdown', skip);
    say(''); store.seen = true; remember();
    setMode('home');
    hint('Wisch durch die Songs, tipp aufs Herz.');
    setTimeout(() => { if (mode === 'home') hint(''); }, 9000);
    store.tips.heart = true;
  };
  script = (bar, step) => {
    st.bright = Math.max(st.bright, 0.16 + bar * 0.03);
    while (next < LINES.length && (bar > LINES[next][0] || (bar === LINES[next][0] && step >= LINES[next][1]))) { const text = LINES[next++][2](); say(text); native.speak(text); }
    if (bar >= dropBar(song)) reveal();
  };
  play({ delay: 0.9 });
  addEventListener('pointerdown', skip);                  // a new touch, not the finger that is still there
}
async function laterStart() {
  const fresh = songs.findIndex(s => s.tape && !store.tips[bestKey(s)]);
  load(fresh < 0 ? index : fresh); paint(true);
  setMode('home');
  hint(`${greeting(new Date())}, Dr Manima. ${fresh < 0 ? 'Tipp aufs Herz.' : 'Das hier ist jetzt dein echter Song. Tipp aufs Herz.'}`);
  if (fresh >= 0) { store.tips[bestKey(songs[fresh])] = true; remember(); }
  openWish(start.open);
}

// ── Building beats ────────────────────────────────────────────────────────────────────────────
const NAMES = { kick: 'Kick', snare: 'Snare', hat: 'Hi-Hat', perc: 'Perc', bass: 'Bass', lead: 'Melodie' };
const FORCE = ['', 'leise', 'normal', 'stark', 'Doppelschlag', 'Dreierschlag'];
const SOUND = { drum_low: 'Trommel tief', drum_high: 'Trommel hoch', drum_slap: 'Trommel, Rand', rim: 'Rim', shaker: 'Shaker', hat_open: 'offene Hi-Hat' };
let bar = 0, undo = [], edit = null, noteTimer;
const track = () => TRACKS[st.focus];
const tell = (text, keep) => { $('note').textContent = text; clearTimeout(noteTimer); if (!keep) noteTimer = setTimeout(() => { $('note').textContent = ''; }, 2200); };

const radio = (holder, names, choose) => names.map((n, i) => { const b = el('button', { textContent: n }); b.setAttribute('role', 'radio'); b.onclick = () => choose(i); holder.append(b); return b; });
const trackChips = radio($('tracks'), TRACKS.map(t => NAMES[t]), i => { st.focus = i; native.vibrate(10); showBuild(); });
const barChips = radio($('bars').firstElementChild, ['1', '2', '3', '4'], i => { bar = i; native.vibrate(10); showBuild(); });
barChips.forEach((b, i) => { b.ariaLabel = `Takt ${i + 1}`; });
function showBuild() {
  trackChips.forEach((b, i) => b.setAttribute('aria-checked', i === st.focus));
  barChips.forEach((b, i) => b.setAttribute('aria-checked', i === bar));
  $('tempo').querySelector('output').textContent = `${song.bpm} BPM`;
  $('buildTitle').textContent = song.title;
  $('undo').disabled = !undo.length;
}
const keep = () => { store.edits[song.id] = { bpm: song.bpm, patterns: clonePatterns(patterns) }; remember(); showBuild(); };
const mark = () => { undo.push({ bpm: song.bpm, patterns: clonePatterns(patterns), edited: !!store.edits[song.id] }); if (undo.length > 50) undo.shift(); };
function tempo(bpm) { song.bpm = Math.max(60, Math.min(190, bpm)); if (player?.playing) player.setTempo(song.bpm); }

function audition(t, v) {
  if (!ready || !v || ctx.state !== 'running') return;
  const now = ctx.currentTime;
  if (t === 'bass' || t === 'lead') { engine.fresh(now); engine.note(t === 'bass' ? song.bassSound : song.leadSound, v.n, now, 0.3, t === 'bass' ? 0.5 : 0.5, engine.master, { room: 0.15 }); } else if (!player.playing) {
    engine.fresh(now);
    for (const n of t === 'perc' ? [song.kit.perc[v - 1]].flat() : [song.kit[t]]) engine.hit(n, now, [0, 0.4, 0.6, 0.8, 0.6, 0.6][v], engine.master);
  }
}
function setNote(list, i, n) {
  let next = i + 1; while (next < TOTAL && !list[next]) next++;
  const old = list[i];
  list[i] = { n, l: old?.l ?? Math.min(next - i, 3) };
  for (let k = i - 1; k >= 0; k--) if (list[k]) { list[k].l = Math.min(list[k].l, i - k); break; }
}
const describe = (t, v) => (!v ? '' : t === 'perc' ? [song.kit.perc[v - 1]].flat().map(n => SOUND[n]).join(' + ') : typeof v === 'object' ? noteName(v.n) : FORCE[v]);

const canvas = $('gl');
canvas.addEventListener('pointerdown', e => {
  if (mode !== 'build' || edit) return;
  const h = stage.pick(e.clientX, e.clientY);
  if (!h) return;
  if (h === 'heart') { toggle(); return; }
  if (h.ring !== st.focus) { st.focus = h.ring; native.vibrate(10); showBuild(); return; }
  ctx.resume();
  canvas.setPointerCapture(e.pointerId);
  const t = track(), i = bar * STEPS + h.step, was = patterns[t][i], drum = DRUMS.includes(t), start = stage.polar(e.clientX, e.clientY);
  mark();
  edit = { id: e.pointerId, t, i, step: h.step, was, drum, r: start.r, way: null, value: 0 };
  if (!was) {
    if (drum) patterns[t][i] = t === 'perc' ? 1 + Math.min(2, Math.floor(h.height * 3)) : h.step % 4 ? 2 : 3;
    else setNote(patterns[t], i, nearestNote(t, h.height));
    audition(t, patterns[t][i]);
  }
  edit.value = patterns[t][i];
  stage.hit(st.focus, h.step); native.vibrate(12);
  tell(`${NAMES[t]}, Schlag ${h.step + 1}: ${describe(t, patterns[t][i])}`, true);
});
const nearestNote = (t, height) => { const target = t === 'bass' ? 20 + 21 * height : 60 + 23 * height; return scaleNotes(song, t).reduce((a, b) => (Math.abs(b - target) < Math.abs(a - target) ? b : a)); };
canvas.addEventListener('pointermove', e => {
  if (edit?.id !== e.pointerId) return;
  const at = stage.polar(e.clientX, e.clientY), { t, i, drum } = edit;
  if (!at) return;
  if (!edit.way) edit.way = drum && at.step !== edit.step ? 'paint' : Math.abs(at.r - edit.r) > 0.09 ? 'value' : null;
  if (edit.way === 'paint') {
    const k = bar * STEPS + at.step, v = edit.was ? 0 : edit.value;
    if (at.step === edit.step || patterns[t][k] === v) return;
    if (edit.was) patterns[t][i] = 0;
    patterns[t][k] = v; stage.hit(st.focus, at.step); native.vibrate(8);
  } else if (edit.way === 'value') {
    let v;
    if (drum) v = Math.max(1, Math.min(t === 'hat' ? 5 : 3, edit.value + Math.round((at.r - edit.r) / 0.16)));
    else v = { ...patterns[t][i], n: nearestNote(t, at.height) };
    if ((drum ? v : v.n) === (drum ? patterns[t][i] : patterns[t][i].n)) return;
    patterns[t][i] = v; stage.hit(st.focus, edit.step, 0.7); audition(t, v); native.vibrate(8);
    tell(`${NAMES[t]}, Schlag ${edit.step + 1}: ${describe(t, v)}`, true);
  }
});
const editEnd = e => {
  if (edit?.id !== e.pointerId) return;
  if (edit.was && !edit.way) { patterns[edit.t][edit.i] = 0; tell(''); } else tell($('note').textContent);
  edit = null; keep();
};
canvas.addEventListener('pointerup', editEnd);
canvas.addEventListener('pointercancel', editEnd);

$('goBuild').onclick = async () => {
  await loading;
  bar = 0; undo = []; st.focus = 0; setMode('build'); showBuild();
  tell(live ? 'Hier baust du deinen eigenen Beat. Das Original bleibt, wie es ist.' : 'Tipp auf den äußeren Ring. Zieh nach außen für lauter oder höher.', true);
  play({ mode: 'loop' });
};
document.querySelector('#build .back').onclick = () => closeBuild();
function closeBuild() { setMode('home'); paint(); hint(''); if (player.playing) play({ fromBar: dropBar(onAir()[0]) }); }
const [slower, faster] = $('tempo').querySelectorAll('button');
for (const [b, d] of [[slower, -1], [faster, 1]]) {
  let timer;
  b.onpointerdown = () => { mark(); const step = () => { tempo(song.bpm + d); showBuild(); }; step(); timer = setTimeout(() => { timer = setInterval(step, 70); }, 380); };
  b.onpointerup = b.onpointercancel = b.onpointerleave = () => { if (timer) { clearInterval(timer); timer = 0; keep(); } };
  b.onclick = e => { if (e.detail === 0) { mark(); tempo(song.bpm + d); keep(); } };
}
$('copyBar').onclick = () => {
  mark();
  const t = track(), part = patterns[t].slice(bar * STEPS, bar * STEPS + STEPS);
  for (let i = 0; i < TOTAL; i++) { const v = part[i % STEPS]; patterns[t][i] = v && typeof v === 'object' ? { ...v } : v; }
  keep(); tell(`${NAMES[t]}: Takt ${bar + 1} spielt jetzt viermal.`);
};
$('dice').onclick = () => { mark(); const t = track(); patterns[t] = throwTrack(song, patterns, t); keep(); native.vibrate(10, 40, 10, 40, 20); patterns[t].slice(bar * 16, bar * 16 + 16).forEach((v, s) => { if (v) stage.hit(st.focus, s, 0.8); }); tell(`${NAMES[t]} neu gewürfelt.`); };
$('undo').onclick = () => {
  const old = undo.pop();
  if (!old) return;
  Object.assign(patterns, old.patterns); tempo(old.bpm);
  if (old.edited) keep(); else { delete store.edits[song.id]; remember(); showBuild(); }
  tell('Rückgängig gemacht.');
};

// ── Saving ────────────────────────────────────────────────────────────────────────────────────
let busy = false;
const fileName = extra => `Zemra ${song.title} ${song.bpm} BPM ${keyName(song).replace('-Moll', 'm').replace(/^./, c => c.toUpperCase())}${extra}`.replace(/’/g, "'");
async function saveAs(button, kind) {
  if (busy || !ready) return;
  busy = true;
  const label = button.firstChild, text = label.textContent, still = clonePatterns(patterns), own = { ...song }, step = p => { label.textContent = `${text}: ${Math.round(p * 100)} %`; };
  try {
    let last;
    if (kind === 'midi') last = await native.save(`${fileName('')}.mid`, 'audio/midi', toMidi(own, still));
    else if (kind === 'stems') {
      for (const [i, t] of [...TRACKS, 'chords'].entries()) {
        step(i / 7);
        last = await native.save(`${fileName('')} ${NAMES[t] ?? 'Akkorde'}.wav`, 'audio/wav', toWav(await renderSong(sounds, own, still, { loop: true, only: [t] }), 0.9));
        if (!last) break;
      }
    } else {
      step(0);
      const sound = await renderSong(sounds, own, still, { loop: kind === 'loop', onProgress: step });
      last = await native.save(`${fileName(kind === 'loop' ? ' Loop' : '')}.wav`, 'audio/wav', toWav(sound));
    }
    if (last) { closeSheet(); toast(kind === 'stems' ? 'Sieben Spuren liegen in Downloads/Zemra.' : 'Liegt in Downloads/Zemra.'); if (native.phone && kind !== 'stems') native.share(last, kind === 'midi' ? 'audio/midi' : 'audio/wav'); } else toast('Speichern hat nicht geklappt. Ist noch Platz auf dem Handy?');
  } catch (e) { console.warn(e); toast('Speichern hat nicht geklappt. Schließ andere Apps und versuch es nochmal.'); }
  label.textContent = text; busy = false;
}
const option = (title, small, act) => { const b = el('button', {}, title, el('small', { textContent: small })); b.onclick = () => act(b); return b; };
$('openSave').onclick = () => openSheet('Beat sichern', [
  el('div', { className: 'list' },
    option('Ganzer Song als WAV', 'Mit Intro, Drops und Outro', b => saveAs(b, 'song')),
    option('Loop als WAV', 'Vier Takte, nahtlos', b => saveAs(b, 'loop')),
    option('Einzelne Spuren als WAV', 'Sieben Dateien für dein Musikprogramm', b => saveAs(b, 'stems')),
    option('Noten als MIDI', 'Jede Spur einzeln, für jedes Musikprogramm', b => saveAs(b, 'midi')),
    option('Hook dazu schreiben lassen', 'Gibt Tempo, Tonart und Akkorde an Claude oder ChatGPT weiter', () => openOrder(0)),
    option('Original wiederherstellen', 'Lässt sich rückgängig machen', () => { mark(); const base = songs[index]; Object.assign(patterns, clonePatterns(base.patterns)); tempo(base.bpm); delete store.edits[song.id]; remember(); showBuild(); closeSheet(); tell('Original wiederhergestellt.'); })),
]);

// ── Flying ────────────────────────────────────────────────────────────────────────────────────
$('goFly').onclick = $('again').onclick = () => startFlight();
async function startFlight() {
  await loading;
  flight = new Flight(...onAir());
  const run = flight;
  run.base = st.travel + 2.2 * run.speed;
  setMode('fly');
  delete body.dataset.paused;
  $('score').textContent = ''; $('line').firstElementChild.style.transform = 'scaleX(0)';
  combo(live ? 'Zieh das Schiff. Triff die Kristalle, sonst wird dein Song dumpf.' : 'Zieh das Schiff. Triff die Kristalle, dann hörst du die Melodie.');
  engine.hit('impact', ctx.currentTime, 0.5, engine.master, { room: 0.5 }); native.vibrate(40);
  play({ again: false, gate: run.gate, delay: 2.2, onEnd: () => finish(run) });
}
const combo = text => { if ($('combo').textContent !== text) $('combo').textContent = text; };
function flyFrame(dt) {
  if (body.dataset.paused || !player.playing) return;
  const t = heard(dt), section = sectionAt(player.song, Math.max(0, Math.floor(t / flight.barSec)));
  for (const { type, n } of flight.frame(dt, t, section)) {
    if (live && type !== 'crash') engine.clear(type === 'hit');
    if (type === 'hit') { stage.ship.burst(n.x, n.y, 0, n.long); stage.ship.pluck(); native.vibrate(9); }
    if (type === 'crash') { stage.ship.hurt(); st.shake = 1.4; native.vibrate(90); engine.hit('drum_slap', ctx.currentTime, 0.7, engine.master, { rate: 0.6, room: 0.4 }); }
  }
  if (flight.passed) $('score').textContent = `${flight.percent} %`;
  if (t > 5 || flight.passed > 6) combo(flight.combo >= 8 ? `${flight.combo} in Folge` : '');
  $('line').firstElementChild.style.transform = `scaleX(${Math.max(0, Math.min(1, t / flight.length)).toFixed(3)})`;
}
function finish(run) {
  if (flight !== run) return;
  const p = run.final, best = store.best[bestKey(onAir()[0])] ?? -1, name = rate(p);
  if (p > best) { store.best[bestKey(onAir()[0])] = p; remember(); }
  flight = null; native.focus(false);
  setMode('result'); fit($('rank'), name);
  $('points').textContent = `${p} % der Melodie getroffen.\nLängste Serie: ${run.best}.\n${best < 0 ? 'Das ist dein erster Wert für ' + song.title + '.' : p > best ? `Neuer Rekord, vorher ${best} %.` : `Dein Rekord bleibt bei ${best} %.`}`;
  engine.fresh(ctx.currentTime); engine.hit('impact', ctx.currentTime, 0.6, engine.master, { room: 0.5 }); st.beat = 1.5; native.vibrate(50, 60, 120);
}
function endFlight() { flight = null; delete body.dataset.paused; ctx.resume(); stop(); setMode('home'); fit($('title'), song.title); hint('Tipp aufs Herz.'); }
function pauseFlight() { if (mode !== 'fly' || body.dataset.paused) return; body.dataset.paused = ''; ctx.suspend(); }
$('stop').onclick = pauseFlight;
$('resume').onclick = async () => { await ctx.resume(); delete body.dataset.paused; clock = player.time(); };
$('leave').onclick = endFlight;
$('home2').onclick = () => { setMode('home'); fit($('title'), song.title); hint('Tipp aufs Herz.'); };

// ── Sheets ────────────────────────────────────────────────────────────────────────────────────
let from;
function openSheet(title, kids) {
  from = document.activeElement;
  $('sheetTitle').textContent = title; $('sheetBody').replaceChildren(...kids); $('sheetBody').scrollTop = 0;
  body.dataset.sheet = ''; $('sheet').style.transform = ''; $('sheet').focus({ preventScroll: true });
}
function closeSheet() { if (body.dataset.sheet === undefined) return; delete body.dataset.sheet; $('sheet').style.transform = ''; document.activeElement?.blur(); native.hush(); from?.focus?.({ preventScroll: true, focusVisible: false }); }
$('veil').onclick = closeSheet;
addEventListener('keydown', e => { if (e.key === 'Escape') window.zemraBack(); });
{
  let y = null;
  const grip = $('grip'), sheet = $('sheet');
  grip.onpointerdown = e => { y = e.clientY; grip.setPointerCapture(e.pointerId); sheet.style.transition = 'none'; };
  grip.onpointermove = e => { if (y !== null) sheet.style.transform = `translateY(${Math.max(0, e.clientY - y)}px)`; };
  grip.onpointerup = grip.onpointercancel = e => { const d = e.clientY - y; y = null; sheet.style.transition = ''; if (d > 70 || Math.abs(d) < 5) closeSheet(); else sheet.style.transform = ''; };
}
let toastTimer;
function toast(text) { const t = $('toast'); t.textContent = text; t.classList.add('on'); clearTimeout(toastTimer); toastTimer = setTimeout(() => t.classList.remove('on'), 3600); }

const APPS = { jarvis: 'Jarvis Uhr', mff: 'Future Fight', fortnite: 'Fortnite', claude: 'Claude', chatgpt: 'ChatGPT', spotify: 'Spotify' };
const records = () => SONGS.filter(s => store.best[bestKey(s)] !== undefined).map(s => [s.title, store.best[bestKey(s)]]);
$('openToday').textContent = new Date().toLocaleDateString('de-DE', { weekday: 'long' });
$('openToday').onclick = () => {
  const now = new Date(), i = native.info(), list = lines(now, i, records());
  const facts = el('ul', { className: 'facts' }, ...list.map(l => el('li', {}, el('b', { textContent: l.when }), el('span', {}, el('strong', { textContent: l.what }), el('span', { textContent: l.more })))));
  const apps = el('div', { className: 'apps' }, ...(i.apps ?? []).filter(a => APPS[a]).map(a => { const b = el('button', { textContent: APPS[a] }); b.onclick = () => native.openApp(a); return b; }));
  const daily = option(`Beat des Tages: ${songs[6].genre}, ${songs[6].bpm} BPM`, 'Jeden Tag neu gewürfelt', () => { closeSheet(); go(6); if (!player?.playing && ready) toggle(); });
  const read = el('button', { className: 'main', textContent: 'Vorlesen' });
  read.onclick = () => native.speak(spoken(now, list));
  read.style.width = '100%';
  const listen = el('div', { className: 'list' }, daily, option('Begrüßung nochmal zeigen', 'Der erste Start, von vorn', () => { location.search = 'first'; })); listen.style.margin = '0 0 14px';
  openSheet(now.toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' }), [facts, listen, ...(apps.children.length ? [el('p', { className: 'small', textContent: 'Öffnen' }), apps] : []), ...(native.phone || query.has('demo') ? [read] : [])]);
};

function openOrder(fill) {
  const ready = orders(song), text = el('textarea', { placeholder: 'Was soll deine KI erledigen?', ariaLabel: 'Auftrag' });
  text.value = typeof fill === 'number' ? ready[fill][1] : '';
  const send = (id, name) => async () => {
    if (!text.value.trim()) { text.focus(); toast('Schreib zuerst deinen Auftrag oder nimm einen von unten.'); return; }
    const how = await native.sendTo(id, text.value.trim());
    toast(how === 'sent' ? `An ${name} übergeben. Der Text liegt auch in der Zwischenablage.` : how === 'copied' ? `Kopiert. Füg den Text in ${name} ein.` : `${name} ist nicht installiert. Der Text ist kopiert.`);
  };
  const a = el('button', { className: 'main', textContent: 'An Claude' }), b = el('button', { className: 'side', textContent: 'An ChatGPT' });
  a.onclick = send('claude', 'Claude'); b.onclick = send('chatgpt', 'ChatGPT');
  const list = el('div', { className: 'list' }, ...ready.map(([t, long]) => { const o = el('button', { textContent: t }); o.onclick = () => { text.value = long; text.scrollTop = 0; $('sheetBody').scrollTop = 0; native.vibrate(10); }; return o; }));
  openSheet('Auftrag an deine KI', [text, el('div', { className: 'row' }, a, b), list]);
}
$('openOrder').onclick = () => openOrder();

// ── Phone events ──────────────────────────────────────────────────────────────────────────────
/** Returns true when there was something to go back from. */
window.zemraBack = () => {
  if (body.dataset.sheet !== undefined) { closeSheet(); return true; }
  if (mode === 'fly') { if (body.dataset.paused !== undefined) endFlight(); else pauseFlight(); return true; }
  if (mode === 'build') { closeBuild(); return true; }
  if (mode === 'result') { $('home2').click(); return true; }
  return false;
};
window.zemraNative = (event, data) => {
  if (event === 'pause') { if (mode === 'fly') pauseFlight(); else if (script) ctx.suspend(); else { if (player?.playing) { stop(); hint('Tipp aufs Herz.'); } setTimeout(() => ctx.suspend(), 200); } }
  if (event === 'resume' && body.dataset.paused === undefined) { ctx.resume(); $('openToday').textContent = new Date().toLocaleDateString('de-DE', { weekday: 'long' }); }
  if (event === 'open') openWish(native.info().open);
  if (event === 'insets') { root.setProperty('--top', `${data.top}px`); root.setProperty('--bottom', `${data.bottom}px`); }
};
/** From the menu behind the app icon. */
function openWish(what) {
  if (!store.seen || !what || script) return;
  closeSheet();
  if (what === 'order') openOrder();
  if (what === 'day') { if (mode === 'fly') endFlight(); setMode('home'); go(6); loading.then(() => { if (!player.playing) toggle(); }); }
  if (what === 'fly' && mode !== 'fly') startFlight();
}
if (!native.phone) document.addEventListener('visibilitychange', () => window.zemraNative(document.hidden ? 'pause' : 'resume'));
const start = native.info();
if (start.insets) window.zemraNative('insets', start.insets);

// ── Every frame ───────────────────────────────────────────────────────────────────────────────
let last = performance.now();
function tick(now) {
  requestAnimationFrame(tick);
  if (now - last < 9.5) return;                            // screens above 100 Hz: every second frame saves battery
  const dt = Math.min(0.1, Math.max(0.001, (now - last) / 1000));
  last = now;
  let shown = mode !== 'build' && live ? dropBar(live) : 0, playStep = -1, energy = 0.35;
  if (flight) flyFrame(dt);
  if (player?.playing && body.dataset.paused === undefined) {
    const t = flight ? clock : heard(dt), n = Math.floor(t / player.barSec * STEPS);
    if (lastStep === null || n < lastStep || n - lastStep > 6) lastStep = n - 1;
    while (lastStep < n) {
      lastStep++;
      if (lastStep < 0) continue;
      const b = Math.floor(lastStep / STEPS), section = player.mode === 'loop' ? { on: new Set(TRACKS), energy: 1 } : sectionAt(player.song, b);
      if (section) onStep(b, lastStep % STEPS, section);
    }
    if (player.playing && n >= 0) { shown = cell(player.patterns, Math.floor(n / STEPS), 0) / STEPS; playStep = n % STEPS; energy = player.mode === 'loop' ? 0.7 : sectionAt(player.song, Math.floor(n / STEPS))?.energy ?? 0.3; }
  } else if (!flight) {                                    // at rest the heart keeps beating
    idle -= dt;
    if (idle < 0) {
      idle = 1.15; st.beat = mode === 'dark' ? 0.9 : 0.55;
      if (mode === 'dark' && ready && ctx.state === 'running') { engine.hit('heart_lub', ctx.currentTime, 0.9, engine.master); engine.hit('heart_dub', ctx.currentTime + 0.17, 0.6, engine.master); }
      if (mode === 'dark' && ready) native.vibrate(28, 130, 16);
    }
  }
  if (mode === 'build') { barChips.forEach((b, i) => b.classList.toggle('now', player?.playing && i === shown)); stage.pads(patterns, bar, TRACKS, shown === bar ? playStep : -1); } else if (st.mode !== 'dark') stage.pads(onAir()[1], shown, TRACKS, playStep);
  const dive = mode === 'fly' ? 1 : 0;
  st.dive += (dive - st.dive) * (1 - Math.exp(-(dive ? 4.2 : 12) * dt));
  st.yaw += ((st.yawTo ?? 0) - st.yaw) * (1 - Math.exp(-10 * dt));
  if (st.bright < 1 && mode === 'home') st.bright = 1;
  stage.frame(dt, flight ?? { energy, warp: 0 });
  if (mode === 'home') breathe($('title'));
  if (mode === 'result') breathe($('rank'));
}
requestAnimationFrame(tick);
addEventListener('resize', () => { if (mode === 'home') fit($('title'), song.title); });

if (query.has('test')) window.zemra = { store, st, stage, songs, go, play, stop, ctx, native, get song() { return song; }, get live() { return live; }, get engine() { return engine; }, get patterns() { return patterns; }, get player() { return player; }, get flight() { return flight; }, get ready() { return ready; }, get mode() { return mode; }, renderSong, toWav, toMidi, get sounds() { return sounds; } };
document.fonts.load('800 78px Anybody', 'Zemraë').catch(() => {}).then(() => own).then(() => (store.seen && !query.has('first') ? laterStart() : firstStart()));
