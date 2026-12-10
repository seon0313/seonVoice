import { describe, expect, it } from 'vitest';
import { parseMidi } from '../src/karaoke/midi';
import { noteAt, type MelodyTrack } from '../src/karaoke/melody';
import { extractMelody } from '../src/karaoke/extract';
import { KaraokeCoach } from '../src/karaoke/coach';
import { parseYouTubeId } from '../src/karaoke/youtube';
import { synthVowel, VOWELS } from '../src/dsp/synth';
import { midiToHz } from '../src/dsp/music';
import type { PitchFeature } from '../src/core/types';

/** 테스트용 SMF 생성: 트랙들 = [ [midi, startBeat, beats][] ], 120bpm 기본 */
function buildMidi(tracks: [number, number, number][][], tempoUs?: number, channelOf = (t: number) => t): Uint8Array {
  const vl = (v: number) => {
    const out = [v & 0x7f];
    while ((v >>= 7)) out.unshift((v & 0x7f) | 0x80);
    return out;
  };
  const tpq = 480;
  const chunks: number[][] = [];
  tracks.forEach((notes, ti) => {
    const ev: { tick: number; bytes: number[] }[] = [];
    if (ti === 0 && tempoUs) ev.push({ tick: 0, bytes: [0xff, 0x51, 3, (tempoUs >> 16) & 255, (tempoUs >> 8) & 255, tempoUs & 255] });
    const ch = channelOf(ti);
    for (const [m, s, d] of notes) {
      ev.push({ tick: s * tpq, bytes: [0x90 | ch, m, 100] });
      ev.push({ tick: (s + d) * tpq, bytes: [0x80 | ch, m, 0] });
    }
    ev.sort((a, b) => a.tick - b.tick || (a.bytes[0] & 0xf0) - (b.bytes[0] & 0xf0));
    const data: number[] = [];
    let last = 0;
    for (const e of ev) {
      data.push(...vl(e.tick - last), ...e.bytes);
      last = e.tick;
    }
    data.push(0, 0xff, 0x2f, 0);
    chunks.push([0x4d, 0x54, 0x72, 0x6b, (data.length >> 24) & 255, (data.length >> 16) & 255, (data.length >> 8) & 255, data.length & 255, ...data]);
  });
  const hdr = [0x4d, 0x54, 0x68, 0x64, 0, 0, 0, 6, 0, 1, 0, tracks.length, (tpq >> 8) & 255, tpq & 255];
  return Uint8Array.from([...hdr, ...chunks.flat()]);
}

describe('MIDI', () => {
  const melody: [number, number, number][] = Array.from({ length: 16 }, (_, i) => [60 + (i % 8), i, 1]);
  const chords: [number, number, number][] = Array.from({ length: 8 }, (_, i) => [[36, 43, 48], [41, 48, 53]][i % 2].map((m) => [m, i * 2, 2] as [number, number, number])).flat();

  it('converts ticks to seconds with tempo (120bpm default, 0.5s per beat)', () => {
    const t = parseMidi(buildMidi([melody]));
    expect(t.notes[1].start).toBeCloseTo(0.5, 6);
    expect(t.notes[1].midi).toBe(61);
  });

  it('applies a tempo meta event (100bpm → 0.6s per beat)', () => {
    const t = parseMidi(buildMidi([melody], 600000));
    expect(t.notes[2].start).toBeCloseTo(1.2, 6);
  });

  it('picks the monophonic vocal-range track over chords', () => {
    const t = parseMidi(buildMidi([chords, melody]));
    expect(t.notes.length).toBe(16);
    expect(t.notes[0].midi).toBe(60);
  });

  it('rejects non-MIDI data', () => {
    expect(() => parseMidi(new Uint8Array([1, 2, 3, 4]))).toThrow();
  });
});

describe('noteAt', () => {
  const track: MelodyTrack = { title: '', source: 'manual', notes: [{ start: 0, end: 1, midi: 60 }, { start: 1.5, end: 2, midi: 62 }] };
  it('finds the active note or null in rests', () => {
    expect(noteAt(track, 0.5)?.midi).toBe(60);
    expect(noteAt(track, 1.2)).toBeNull();
    expect(noteAt(track, 1.7)?.midi).toBe(62);
    expect(noteAt(track, 5)).toBeNull();
  });
});

describe('melody extraction from a mix', () => {
  it('recovers a sung melody over bass + chord accompaniment', () => {
    const sr = 22050;
    const seq = [60, 64, 67, 64, 62, 65, 69, 67]; // C4 E4 G4 E4 D4 F4 A4 G4
    const dur = 0.5;
    const n = Math.round(seq.length * dur * sr);
    const mix = new Float32Array(n);
    seq.forEach((m, i) => {
      const v = synthVowel({ f0: midiToHz(m), formants: VOWELS[(['a', 'e', 'o', 'i'] as const)[i % 4]], vibratoHz: 5.5, vibratoCents: 25 }, sr, dur);
      mix.set(v, Math.round(i * dur * sr));
    });
    // 반주: 베이스(C2/F2) + 화음 패드(C3 E3 G3) — 보컬보다 약간 작게
    for (let i = 0; i < n; i++) {
      const t = i / sr;
      const bass = Math.floor(t / 1) % 2 ? midiToHz(41) : midiToHz(36);
      mix[i] += 0.25 * Math.sin(2 * Math.PI * bass * t);
      for (const m of [48, 52, 55]) mix[i] += 0.06 * Math.sin(2 * Math.PI * midiToHz(m) * t);
    }
    const track = extractMelody(mix, sr, 'test');
    let correct = 0;
    let total = 0;
    for (let t = 0.1; t < seq.length * dur - 0.1; t += 0.02) {
      const truth = seq[Math.floor(t / dur)];
      if (Math.abs(t - Math.round(t / dur) * dur) < 0.08) continue; // 음 경계 제외
      total++;
      if (noteAt(track, t)?.midi === truth) correct++;
    }
    expect(correct / total).toBeGreaterThan(0.85);
  });
});

describe('KaraokeCoach', () => {
  const track: MelodyTrack = { title: '', source: 'manual', notes: [{ start: 0, end: 10, midi: 69 }] };
  const pitch = (midiFloat: number): PitchFeature => {
    const m = Math.round(midiFloat);
    return { voiced: true, f0: midiToHz(midiFloat), confidence: 1, note: '', midi: m, cents: (midiFloat - m) * 100 };
  };
  const run = (coach: KaraokeCoach, midiFloat: number) => {
    let g;
    for (let t = 1; t < 1.5; t += 0.02) g = coach.update(t, pitch(midiFloat));
    return g!;
  };

  it('says ok within tolerance, up when flat, down when sharp', () => {
    expect(run(new KaraokeCoach(track), 69.1).state).toBe('ok');
    const flat = run(new KaraokeCoach(track), 68.4);
    expect(flat.state).toBe('up');
    expect(flat.diffCents).toBeCloseTo(-60, 0);
    expect(run(new KaraokeCoach(track), 69.8).state).toBe('down');
  });

  it('ignores octave difference when octaveFree, not otherwise', () => {
    expect(run(new KaraokeCoach(track, { octaveFree: true }), 57).state).toBe('ok');
    expect(run(new KaraokeCoach(track, { octaveFree: false }), 57).state).toBe('up');
  });

  it('applies key transpose to the target', () => {
    const g = run(new KaraokeCoach(track, { transpose: 2 }), 71);
    expect(g.state).toBe('ok');
    expect(g.target?.midi).toBe(71);
  });

  it('reports rest outside notes and silent when not singing a note', () => {
    const c = new KaraokeCoach(track);
    expect(c.update(20, pitch(60)).state).toBe('rest');
    expect(c.update(2, { ...pitch(60), voiced: false }).state).toBe('silent');
  });

  it('scores the fraction of in-tune singing time', () => {
    const c = new KaraokeCoach(track);
    for (let t = 1; t < 2; t += 0.02) c.update(t, pitch(69));
    for (let t = 2; t < 3; t += 0.02) c.update(t, pitch(67));
    expect(c.score).toBeGreaterThan(40);
    expect(c.score).toBeLessThan(60);
  });
});

describe('parseYouTubeId', () => {
  it.each([
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=x', 'dQw4w9WgXcQ'],
    ['https://youtu.be/dQw4w9WgXcQ?t=10', 'dQw4w9WgXcQ'],
    ['youtube.com/shorts/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://m.youtube.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://music.youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
  ])('%s', (url, id) => expect(parseYouTubeId(url)).toBe(id));
  it('rejects other sites', () => expect(parseYouTubeId('https://example.com/watch?v=dQw4w9WgXcQ')).toBeNull());
});

describe('manual sync', () => {
  it('aligns the first note to the tap moment', async () => {
    const { offsetForFirstNoteAt } = await import('../src/karaoke/sync');
    const track: MelodyTrack = { title: '', source: 'midi', notes: [{ start: 12.5, end: 13, midi: 60 }] };
    expect(3.2 + offsetForFirstNoteAt(track, 3.2)).toBeCloseTo(12.5, 9);
  });
});
