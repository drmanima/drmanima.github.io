// Turns song data into sound. The same code plays live and renders the WAV file.
import { DRUMS, STEPS, TOTAL, FORMS, formBars, sectionAt, stepSeconds, stepTime } from './songs.js';

const LEVEL = { kick: 0.8, snare: 0.66, hat: 0.44, perc: 0.5, bass: 0.5, lead: 0.56, chords: 0.3 };
const SOUND_LEVEL = {
  shaker: 0.75, hat_soft: 0.8, hat_open: 0.55, rim: 0.6, drum_low: 0.95, drum_high: 0.7, drum_slap: 0.65, snare_dembow: 0.85,
  snare_drill: 0.9, ciftelia: 1.25, klarinet: 0.5, bell: 0.75, mallet: 0.95, lead: 0.55, rhodes: 0.62, pad: 0.8, b808: 1.05, bhouse: 0.8,
};
const PAN = { hat: 0.18, perc: -0.22, lead: 0.06 };
const chance = n => { const x = Math.sin(n * 127.1 + 311.7) * 43758.5453; return x - Math.floor(x); };

export async function loadSounds(ctx, base, onProgress) {
  const index = await (await fetch(base + 'sounds.json')).json();
  const names = ['kick_trap', 'kick_afro', 'kick_house', 'kick_dembow', 'clap', 'snare_drill', 'snare_dembow', 'snare_big', 'rim', 'hat', 'hat_soft', 'hat_open',
    'shaker', 'drum_low', 'drum_high', 'drum_slap', 'crash', 'riser', 'impact', 'heart_lub', 'heart_dub', 'room'];
  for (const [k, notes] of Object.entries(index)) for (const n of notes) names.push(`${k}_${n}`);
  const buffers = {};
  let done = 0;
  await Promise.all(names.map(async n => {
    const r = await fetch(`${base}${n}.flac`);
    if (!r.ok) throw new Error(`${n}: ${r.status}`);
    buffers[n] = await ctx.decodeAudioData(await r.arrayBuffer());
    onProgress?.(++done / names.length);
  }));
  return { buffers, index };
}

export class Engine {
  constructor(ctx, sounds) {
    this.ctx = ctx;
    this.sounds = sounds;
    this.active = new Set();
    const g = (v, to) => { const n = ctx.createGain(); n.gain.value = v; if (to) n.connect(to); return n; };
    this.out = g(1, ctx.destination);
    const clip = ctx.createWaveShaper();
    clip.curve = Float32Array.from({ length: 2049 }, (_, i) => { const x = (i / 1024 - 1) * 1.6; return Math.tanh(x * 1.05) * 0.9; });
    clip.oversample = '2x';
    clip.connect(this.out);
    const drive = g(0.625 * 1.16, clip);
    const air = new BiquadFilterNode(ctx, { type: 'highshelf', frequency: 6500, gain: 3 }), rumble = new BiquadFilterNode(ctx, { type: 'highpass', frequency: 28, Q: 0.7 });
    const glue = new DynamicsCompressorNode(ctx, { threshold: -14, knee: 8, ratio: 2.2, attack: 0.018, release: 0.16 });
    glue.connect(rumble); rumble.connect(air); air.connect(drive);
    this.master = g(0.8, glue);
    this.drums = g(1, this.master);
    this.bass = g(1, this.master);
    this.duck = g(1, this.master);
    this.tone = new BiquadFilterNode(ctx, { type: 'lowpass', frequency: 18000, Q: 0.6 });
    this.tone.connect(this.duck);
    this.music = g(1, this.tone);
    const room = ctx.createConvolver();
    room.buffer = sounds.buffers.room;
    room.connect(g(0.55, this.duck));
    this.room = g(1, room);
    // Echo that jumps from left to right, in time with the song
    this.echo = g(1);
    this.dl = ctx.createDelay(2); this.dr = ctx.createDelay(2);
    const l = ctx.createStereoPanner(), r = ctx.createStereoPanner(), soft = new BiquadFilterNode(ctx, { type: 'bandpass', frequency: 1500, Q: 0.4 });
    l.pan.value = -0.7; r.pan.value = 0.7;
    this.echo.connect(soft); soft.connect(this.dl);
    this.dl.connect(l); this.dl.connect(this.dr); this.dr.connect(r);
    this.dr.connect(g(0.38, this.dl));
    l.connect(g(0.5, this.duck)); r.connect(g(0.5, this.duck));
    l.connect(g(0.25, this.room)); r.connect(g(0.25, this.room));
    this.pans = Object.fromEntries(Object.entries(PAN).map(([k, v]) => { const p = ctx.createStereoPanner(); p.pan.value = v; p.connect(k === 'lead' ? this.music : this.drums); return [k, p]; }));
    this.meter = ctx.createAnalyser?.();
    if (this.meter) { this.meter.fftSize = 1024; this.meter.smoothingTimeConstant = 0.6; clip.connect(this.meter); }
    // A finished recording is already mixed: it goes straight out. Its filter closes when the pilot misses.
    this.veil = new BiquadFilterNode(ctx, { type: 'lowpass', frequency: ctx.sampleRate / 2, Q: 0.4 });
    this.tapeOut = g(1, this.out);
    this.veil.connect(this.tapeOut);
    if (this.meter) this.tapeOut.connect(this.meter);
  }

  setTempo(song) {
    const s = stepSeconds(song.bpm);
    this.dl.delayTime.value = s * 3;
    this.dr.delayTime.value = s * (song.bpm > 125 ? 4 : 3);
  }

  /** Plays one buffer. Returns its gain node's param so that a note can be ended early. */
  hit(name, t, vol, to, { rate = 1, room = 0, echo = 0, stop } = {}) {
    const src = this.ctx.createBufferSource(), amp = this.ctx.createGain();
    src.buffer = this.sounds.buffers[name];
    src.playbackRate.value = rate;
    amp.gain.value = vol;
    src.connect(amp); amp.connect(to);
    if (room) { const s = this.ctx.createGain(); s.gain.value = room; amp.connect(s); s.connect(this.room); }
    if (echo) { const s = this.ctx.createGain(); s.gain.value = echo; amp.connect(s); s.connect(this.echo); }
    src.start(t);
    if (stop) src.stop(stop);
    this.active.add(src);
    src.onended = () => { this.active.delete(src); amp.disconnect(); };
    return { src, amp };
  }

  note(sound, midi, t, len, vol, to, fx = {}) {
    const notes = this.sounds.index[sound];
    let base = notes[0];
    for (const n of notes) if (Math.abs(n - midi) < Math.abs(base - midi)) base = n;
    const release = fx.release ?? 0.08, end = t + len;
    const h = this.hit(`${sound}_${base}`, t, vol * (SOUND_LEVEL[sound] ?? 1), to, { ...fx, rate: 2 ** ((midi - base) / 12), stop: end + release * 5 });
    h.amp.gain.setValueAtTime(h.amp.gain.value, Math.max(t, end));
    h.amp.gain.setTargetAtTime(0, end, release);
    return h;
  }

  /**
   * Schedules everything that starts on one step. "section" decides which tracks play,
   * "gate" may turn a melody note down (used while flying).
   */
  step({ song, patterns, section, bar, step, t, gate }) {
    const i = (bar % 4) * STEPS + step, on = section.on, sec = stepSeconds(song.bpm), lucky = chance(bar * 16 + step), first = bar === section.start && step === 0;
    const accent = step % 4 === 0 ? 1 : step % 2 === 0 ? 0.86 : 0.74, human = 0.94 + 0.12 * lucky;

    if (step === 0) {
      const [a, b] = section.open, f = x => 300 * 60 ** x, at = k => f(a + (b - a) * Math.min(1, k / section.bars)), k = bar - section.start;
      if (first) this.tone.frequency.setValueAtTime(at(0), t);
      if (a !== b) this.tone.frequency.exponentialRampToValueAtTime(at(k + 1), t + sec * STEPS * 0.98);
      if (section.hit && first) { this.hit('impact', t, 0.6, this.master, { room: 0.3 }); this.hit('crash', t, 0.5, this.master, { room: 0.25 }); }
      const riseBars = Math.min(section.bars, Math.max(1, Math.ceil(3.9 / (sec * STEPS))));
      if (section.riser && k === section.bars - riseBars) this.hit('riser', t, 0.55, this.master, { rate: 4 / (riseBars * sec * STEPS), room: 0.3 });
    }
    // The last half bar before a drop belongs to the riser
    const breath = section.riser && bar === section.start + section.bars - 1 && step >= 12;

    if (on.has('heart') && (step === 0 || step === 8)) {
      this.hit('heart_lub', t, 0.9, this.master);
      this.hit('heart_dub', t + 0.17, 0.6, this.master);
    }
    for (const track of DRUMS) {
      const v = patterns[track][i];
      if (!v || !on.has(track) || (breath && track !== 'perc')) continue;
      if (track === 'perc') {
        for (const name of [song.kit.perc[Math.min(v, 3) - 1]].flat())
          this.hit(name, t, LEVEL.perc * (SOUND_LEVEL[name] ?? 1) * (name === 'shaker' ? accent : 0.95) * human, this.pans.perc, { room: name === 'shaker' ? 0.03 : 0.14, rate: 0.985 + 0.03 * lucky });
        continue;
      }
      const name = song.kit[track], vol = LEVEL[track] * (SOUND_LEVEL[name] ?? 1) * [0, 0.45, 0.82, 1, 0.8, 0.8][v] * (track === 'hat' ? accent * human : 1);
      const to = this.pans[track] ?? this.drums, fx = { room: { kick: 0, snare: 0.16, hat: 0.03 }[track] };
      const times = v === 4 ? [0, 0.5] : v === 5 ? [0, 1 / 3, 2 / 3] : [0];
      times.forEach((x, k) => this.hit(name, t + x * sec * (v === 5 ? 1.33 : 1), vol * (1 - 0.18 * k), to, { ...fx, rate: name.startsWith('hat') ? 1 + k * 0.03 : 1 }));
      if (track === 'kick') {
        this.duck.gain.setTargetAtTime(song.id === 'zemra' ? 0.42 : 0.62, t, 0.004);
        this.duck.gain.setTargetAtTime(1, t + 0.05, song.id === 'zemra' ? 0.10 : 0.07);
      }
    }
    const b = patterns.bass[i];
    if (b && on.has('bass') && !breath) {
      const last = this.lastBass, len = b.l * sec * 0.97;
      if (last && last.end > t - 0.01) { last.amp.gain.cancelScheduledValues(t); last.amp.gain.setTargetAtTime(0, t, 0.006); }
      const h = this.note(song.bassSound, b.n, t, len, LEVEL.bass, this.bass, { release: 0.03 });
      if (song.glide && last && last.end > t - sec && Math.abs(last.n - b.n) > 2) {
        const r = h.src.playbackRate.value;
        h.src.playbackRate.setValueAtTime(r * 2 ** ((last.n - b.n) / 12), t);
        h.src.playbackRate.exponentialRampToValueAtTime(r, t + 0.075);
      }
      this.lastBass = { amp: h.amp, end: t + len, n: b.n };
    }
    const solo = on.has('leadB'), tune = solo ? song.leadBreak ?? patterns.lead : patterns.lead, n = tune[i];
    if (n && (on.has('lead') || solo)) {
      const sound = solo ? song.leadB : song.leadSound, passed = gate ? gate(bar, step) : 1;
      const long = sound === 'klarinet' || sound === 'lead';
      this.note(sound, n.n, t, n.l * sec * (long ? 0.92 : 1.5), LEVEL.lead * (0.88 + 0.12 * accent) * passed, this.pans.lead,
        { room: solo ? 0.42 : 0.2, echo: (sound === 'lead' ? 0.12 : 0.26) * passed, release: long ? 0.06 : 0.14 });
    }
    if (on.has('chords')) for (const [s, l] of on.has('kick') || song.padToo ? song.chordRhythm : [[0, 16]]) if (s === step) {
      const chord = song.chords[bar % 4], pad = song.chordSound === 'pad';
      const soft = song.padToo && !on.has('kick');
      if (!soft) chord.forEach((m, k) => this.note(song.chordSound, m, t + (pad ? 0 : k * 0.006), l * sec, LEVEL.chords * (pad ? 0.72 : s ? 0.85 : 1), this.music, { room: pad ? 0.25 : 0.3, echo: pad ? 0 : 0.12, release: pad ? 0.25 : 0.1 }));
    }
    if (song.padToo && step === 0 && on.has('chords')) song.chords[bar % 4].forEach(m => this.note('pad', m, t, sec * STEPS, LEVEL.chords * (on.has('kick') ? 0.34 : 0.8), this.music, { room: 0.35, release: 0.3 }));
  }

  /** Plays a recording so that "from" (seconds in the file) sounds at time t. */
  tape({ buffer, gain }, t, from) {
    const src = this.ctx.createBufferSource(), amp = this.ctx.createGain();
    src.buffer = buffer;
    src.connect(amp); amp.connect(this.veil);
    amp.gain.setValueAtTime(from > 0 ? 0 : gain, t);
    if (from > 0) amp.gain.linearRampToValueAtTime(gain, t + 0.012);
    src.start(t, from);
    this.active.add(src);
    src.onended = () => { this.active.delete(src); amp.disconnect(); };
  }

  /** On course the recording is clear, off course it sounds as if through a wall. */
  clear(yes) {
    const t = this.ctx.currentTime;
    this.veil.frequency.setTargetAtTime(yes ? this.ctx.sampleRate / 2 : 380, t, yes ? 0.012 : 0.05);
    this.tapeOut.gain.setTargetAtTime(yes ? 1 : 0.8, t, 0.03);
  }

  silence(fade = 0.05) {
    const t = this.ctx.currentTime, g = this.out.gain, old = [...this.active];
    g.cancelScheduledValues(t);
    g.setValueAtTime(g.value, t);
    g.linearRampToValueAtTime(0, t + fade);
    for (const s of old) try { s.stop(t + fade); } catch { /* already over */ }
    this.lastBass = null;
    return t + fade;
  }

  /** Clears what an earlier song left on the shared controls. */
  fresh(t) {
    for (const p of [this.duck.gain, this.tone.frequency, this.out.gain, this.veil.frequency, this.tapeOut.gain]) p.cancelScheduledValues(t);
    this.duck.gain.setValueAtTime(1, t);
    this.tone.frequency.setValueAtTime(18000, t);
    this.veil.frequency.setValueAtTime(this.ctx.sampleRate / 2, t);
    this.tapeOut.gain.setValueAtTime(1, t);
    this.out.gain.setValueAtTime(1, t);
  }
}

export const LOOP = { name: 'Loop', bars: Infinity, start: -1, on: new Set(['kick', 'snare', 'hat', 'perc', 'bass', 'lead', 'chords']), open: [1, 1], energy: 1 };

/** Keeps a song running: always schedules a little ahead of what is heard. */
export class Player {
  constructor(engine) {
    this.e = engine;
    this.playing = false;
  }

  /** mode "form" plays the whole song (looping if "again"), "loop" repeats the four bars. */
  start(song, patterns, { mode = 'form', fromBar = 0, again = true, gate, delay = 0.06, onEnd } = {}) {
    const free = this.playing ? this.e.silence() : this.e.ctx.currentTime;
    Object.assign(this, { song, patterns, mode, again, gate, onEnd, playing: true, bar: fromBar, step: 0, bars: formBars(song) });
    this.barSec = stepSeconds(song.bpm) * STEPS;
    const t = free + delay;
    this.e.fresh(t - 0.005);
    this.e.setTempo(song);
    this.zero = t - fromBar * this.barSec;                 // when bar 0 was or would have been
    this.tape = mode === 'form' ? song.tape : null;
    if (this.tape) this.roll(fromBar);
    clearInterval(this.timer);
    this.timer = setInterval(() => this.pump(), 30);
    this.pump();
  }

  /** Starts the recording. From the first bar on, what comes before the first beat is heard as well. */
  roll(bar) {
    const { zero } = this.tape, t = this.zero + bar * this.barSec, early = bar ? 0 : Math.min(zero, Math.max(0, t - this.e.ctx.currentTime));
    this.e.tape(this.tape, t - early, zero + bar * this.barSec - early);
  }

  pump() {
    const now = this.e.ctx.currentTime;
    while (this.playing) {
      if (this.mode === 'form' && this.bar >= this.bars) {
        const end = this.zero + this.bars * this.barSec;
        if (!this.again) { if (now > end + 0.3) { this.stop(); this.onEnd?.(); } return; }
        this.zero = end; this.bar = 0; this.step = 0;
        if (this.tape) this.roll(0);
      }
      const t = this.zero + this.bar * this.barSec + stepTime(this.step, this.song.bpm, this.song.swing);
      if (t > now + 0.2) return;
      if (this.tape) { this.gate?.(this.bar, this.step); if (++this.step === STEPS) { this.step = 0; this.bar++; } continue; }
      const section = this.mode === 'loop' ? LOOP : sectionAt(this.song, this.bar);
      if (t > now - 0.02) this.e.step({ song: this.song, patterns: this.patterns, section, bar: this.bar, step: this.step, t: Math.max(t, now), gate: this.gate });
      if (++this.step === STEPS) { this.step = 0; this.bar++; }
    }
  }

  stop() {
    if (!this.playing) return;
    this.playing = false;
    clearInterval(this.timer);
    this.e.silence(0.12);
  }

  setTempo(bpm) {
    const now = this.e.ctx.currentTime, at = (now - this.zero) / this.barSec;
    this.song = { ...this.song, bpm };
    this.barSec = stepSeconds(bpm) * STEPS;
    this.zero = now - at * this.barSec;
    this.e.setTempo(this.song);
  }

  /** Seconds since bar 0, as heard right now (the phone's output delay is taken off). */
  time() {
    const c = this.e.ctx;
    return c.currentTime - (c.outputLatency || c.baseLatency || 0) - this.zero;
  }

  position() {
    const s = this.time() / this.barSec * STEPS, n = Math.floor(s);
    return { steps: s, bar: Math.floor(n / STEPS), step: ((n % STEPS) + STEPS) % STEPS };
  }
}

/**
 * Renders the whole song at the rate the sounds were loaded with, or with "loop" just the four bars, as fast as the device can.
 * Bars are scheduled one by one to keep the graph small. A loop is played twice and the second
 * round is kept, so that echoes run over the seam.
 */
export async function renderSong(sounds, song, patterns, { rate = sounds.buffers.room.sampleRate, only, loop, onProgress } = {}) {
  const bars = loop ? 8 : formBars(song), sec = stepSeconds(song.bpm), barSec = STEPS * sec, length = bars * barSec + (loop ? 0.1 : 3), lead = 0.05;
  const ctx = new OfflineAudioContext(2, Math.ceil(length * rate), rate), e = new Engine(ctx, sounds);
  e.setTempo(song);
  const write = bar => {
    let section = loop ? LOOP : sectionAt(song, bar);
    if (only) section = { ...section, on: new Set([...section.on].filter(x => only.includes(x))) };
    for (let step = 0; step < STEPS; step++) e.step({ song, patterns, section, bar, step, t: lead + bar * barSec + stepTime(step, song.bpm, song.swing) });
  };
  write(0);
  for (let bar = 1; bar < bars; bar++) ctx.suspend(lead + bar * barSec - 0.04).then(() => { write(bar); onProgress?.(bar / bars); ctx.resume(); });
  const out = await ctx.startRendering();
  if (!loop) return out;
  const from = Math.round((lead + 4 * barSec) * rate), n = Math.round(4 * barSec * rate), cut = new AudioBuffer({ length: n, numberOfChannels: 2, sampleRate: rate });
  for (const c of [0, 1]) cut.copyToChannel(out.getChannelData(c).subarray(from, from + n), c);
  return cut;
}

/** 16 bit stereo WAV, brought up to just below full scale. */
export function toWav(buffer, level) {
  const n = buffer.length, ch = [buffer.getChannelData(0), buffer.getChannelData(1)], out = new DataView(new ArrayBuffer(44 + n * 4));
  let top = 0;
  for (const c of ch) for (let i = 0; i < n; i++) top = Math.max(top, Math.abs(c[i]));
  const gain = (level ?? (top ? 0.89 / top : 1)) * 32767, clip = v => Math.max(-32768, Math.min(32767, v)), str = (o, s) => [...s].forEach((c, i) => out.setUint8(o + i, c.charCodeAt(0)));
  str(0, 'RIFF'); out.setUint32(4, 36 + n * 4, true); str(8, 'WAVEfmt '); out.setUint32(16, 16, true); out.setUint16(20, 1, true); out.setUint16(22, 2, true);
  out.setUint32(24, buffer.sampleRate, true); out.setUint32(28, buffer.sampleRate * 4, true); out.setUint16(32, 4, true); out.setUint16(34, 16, true); str(36, 'data'); out.setUint32(40, n * 4, true);
  for (let i = 0, o = 44; i < n; i++, o += 4) { out.setInt16(o, clip(ch[0][i] * gain), true); out.setInt16(o + 2, clip(ch[1][i] * gain), true); }
  return new Uint8Array(out.buffer);
}

/** The four bars as a MIDI file: every track on its own, plus the chords. */
export function toMidi(song, patterns) {
  const PPQ = 480, tick = PPQ / 4, num = n => { const o = [n & 127]; while (n >>= 7) o.unshift((n & 127) | 128); return o; };
  const text = s => [...new TextEncoder().encode(s)], u32 = n => [n >>> 24, (n >> 16) & 255, (n >> 8) & 255, n & 255];
  const chunk = (id, data) => [...text(id), ...u32(data.length), ...data];
  const track = (name, events) => {
    const out = [0, 0xff, 3, text(name).length, ...text(name)];
    let at = 0;
    for (const [t, ...bytes] of events.sort((a, b) => a[0] - b[0] || (a[1] & 0xf0) - (b[1] & 0xf0))) { out.push(...num(t - at), ...bytes); at = t; }
    return chunk('MTrk', [...out, ...num(Math.max(0, TOTAL * tick - at)), 0xff, 0x2f, 0]);
  };
  const swung = s => Math.round((s + (s % 2 ? song.swing * 1.6 : 0)) * tick), GM = { kick: [36], snare: [39], hat: [42], perc: [64, 63, 62] }, VEL = [0, 55, 95, 120, 90, 90], tracks = [];
  const us = Math.round(6e7 / song.bpm);
  tracks.push(track(song.title, [[0, 0xff, 0x51, 3, us >> 16, (us >> 8) & 255, us & 255], [0, 0xff, 0x58, 4, 4, 2, 24, 8]]));
  for (const d of DRUMS) {
    const ev = [];
    patterns[d].forEach((v, s) => {
      if (!v) return;
      const parts = v === 4 ? 2 : v === 5 ? 3 : 1, key = GM[d][d === 'perc' ? v - 1 : 0] ?? GM[d][0];
      for (let k = 0; k < parts; k++) { const t = swung(s) + Math.round(k * tick / parts); ev.push([t, 0x99, key, VEL[v]], [t + Math.round(tick / parts * 0.9), 0x89, key, 0]); }
    });
    tracks.push(track({ kick: 'Kick', snare: 'Snare', hat: 'Hi-Hat', perc: 'Percussion' }[d], ev));
  }
  const melodic = (name, ch, list) => tracks.push(track(name, list.flatMap(([s, n, l]) => [[swung(s), 0x90 | ch, n, 100], [Math.round((s + l) * tick) - 8, 0x80 | ch, n, 0]])));
  for (const [t, name, ch] of [['bass', 'Bass', 0], ['lead', 'Melodie', 1]]) melodic(name, ch, patterns[t].flatMap((x, s) => (x ? [[s, x.n, x.l]] : [])));
  melodic('Akkorde', 2, song.chords.flatMap((c, b) => song.chordRhythm.flatMap(([s, l]) => c.map(n => [b * STEPS + s, n, l]))));
  return new Uint8Array([...text('MThd'), ...u32(6), 0, 1, 0, tracks.length, PPQ >> 8, PPQ & 255, ...tracks.flat()]);
}
