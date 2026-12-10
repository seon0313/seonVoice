import { describe, expect, it } from 'vitest';
import { yin } from '../src/dsp/yin';
import { nearestNote } from '../src/dsp/music';
import { areaFunction, formantsFromEnvelope, lpc, lpcEnvelopeDb, sectionsForLength } from '../src/dsp/lpc';
import { simulateTube } from '../src/dsp/tube';
import { applyWindow, decimate, hann, preEmphasis } from '../src/dsp/basic';
import { synthVowel, VOWELS } from '../src/dsp/synth';

const SR = 48000;

function sine(hz: number, sr: number, n: number): Float32Array {
  return Float32Array.from({ length: n }, (_, i) => Math.sin((2 * Math.PI * hz * i) / sr));
}

describe('music', () => {
  it('maps Hz to nearest note and cents', () => {
    expect(nearestNote(440).name).toBe('A4');
    expect(nearestNote(261.63).name).toBe('C4');
    expect(nearestNote(440 * Math.pow(2, 20 / 1200)).cents).toBeCloseTo(20, 1);
  });
});

describe('yin', () => {
  it.each([82.4, 220, 440, 987.8])('tracks a %f Hz sine within 3 cents', (hz) => {
    const sr = 24000;
    const r = yin(sine(hz, sr, 1024), sr, { minHz: 60, maxHz: 1400, threshold: 0.15 });
    expect(Math.abs(1200 * Math.log2(r.f0 / hz))).toBeLessThan(3);
    expect(r.confidence).toBeGreaterThan(0.9);
  });

  it('tracks a synthesized vowel (rich harmonics) without octave errors', () => {
    const x = decimate(synthVowel({ f0: 196, formants: VOWELS.a }, SR, 0.1), 2);
    const r = yin(x.subarray(1200, 2224), SR / 2, { minHz: 60, maxHz: 1400, threshold: 0.15 });
    expect(Math.abs(1200 * Math.log2(r.f0 / 196))).toBeLessThan(5);
  });
});

function analyzeVowel(formants: number[], f0 = 120) {
  const factor = 4;
  const sr = SR / factor;
  const x = decimate(synthVowel({ f0, formants }, SR, 0.2).subarray(4800, 4800 + 1440), factor);
  const { a, k, error } = lpc(applyWindow(preEmphasis(x), hann(x.length)), 14);
  const env = lpcEnvelopeDb(a, error, 512);
  return { formants: formantsFromEnvelope(env, sr / 512, { maxHz: sr / 2 - 100 }), k };
}

describe('lpc formants', () => {
  it.each(Object.entries(VOWELS))('recovers F1/F2 of /%s/ within 12%%', (_, truth) => {
    const { formants } = analyzeVowel(truth);
    for (const target of truth.slice(0, 2)) {
      const closest = formants.reduce((b, f) => (Math.abs(f - target) < Math.abs(b - target) ? f : b), Infinity);
      expect(Math.abs(closest - target) / target).toBeLessThan(0.12);
    }
  });

  it('produces stable reflection coefficients (|k| < 1)', () => {
    const { k } = analyzeVowel(VOWELS.i);
    for (const v of k) expect(Math.abs(v)).toBeLessThan(1);
  });
});

describe('area function (Wakita) vs Kelly-Lochbaum tube', () => {
  let seed = 1;
  const noise = Float32Array.from({ length: 4000 }, () => (seed = (seed * 16807) % 2147483647) / 2147483647 - 0.5);
  const recover = (areas: number[]) => {
    const y = simulateTube(areas, noise);
    return areaFunction(lpc(y.subarray(1000), areas.length).k);
  };
  const corr = (a: ArrayLike<number>, b: ArrayLike<number>) => {
    const n = a.length;
    const ma = Array.from(a).reduce((p, c) => p + c, 0) / n;
    const mb = Array.from(b).reduce((p, c) => p + c, 0) / n;
    let num = 0, da = 0, db = 0;
    for (let i = 0; i < n; i++) { num += (a[i] - ma) * (b[i] - mb); da += (a[i] - ma) ** 2; db += (b[i] - mb) ** 2; }
    return num / Math.sqrt(da * db);
  };

  it.each([
    ['/a/-like (narrow pharynx, wide mouth)', [1, 1, 1, 1, 1, 5, 5, 5, 5, 5]],
    ['/i/-like (wide pharynx, narrow front)', [5, 5, 5, 5, 5, 1, 1, 1, 1, 1]],
    ['flaring horn', [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]],
    ['irregular', [2, 4, 3, 6, 5, 2, 1, 3, 4, 2]],
  ])('recovers %s (glottis→lips order, r > 0.95)', (_, truth) => {
    expect(corr(recover(truth), truth)).toBeGreaterThan(0.95);
  });

  it('is normalized to max 1', () => {
    expect(Math.max(...recover([1, 2, 3, 2, 1, 2, 3, 4]))).toBeCloseTo(1, 6);
  });

  it('chooses ~11 sections for a 17 cm tract at 11.025 kHz', () => {
    expect(sectionsForLength(0.17, 11025)).toBe(11);
  });
});
