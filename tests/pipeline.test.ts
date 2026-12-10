import { describe, expect, it } from 'vitest';
import { Pipeline } from '../src/core/pipeline';
import { Framer } from '../src/core/framer';
import type { Analyzer, Frame } from '../src/core/types';
import { createDefaultPipeline } from '../src/analyzers';
import { synthVowel, VOWELS } from '../src/dsp/synth';

describe('Pipeline', () => {
  it('orders analyzers by dependency regardless of registration order', () => {
    const mk = (id: any, requires: any[]): Analyzer => ({ id, requires, analyze: () => ({}) as any });
    const p = new Pipeline().addAnalyzer(mk('formants', ['pitch'])).addAnalyzer(mk('pitch', ['level'])).addAnalyzer(mk('level', []));
    expect(p.analyzerOrder).toEqual(['level', 'pitch', 'formants']);
  });

  it('rejects duplicate analyzers', () => {
    const a: Analyzer = { id: 'level', requires: [], analyze: () => undefined };
    expect(() => new Pipeline().addAnalyzer(a).addAnalyzer(a)).toThrow();
  });
});

describe('Framer', () => {
  it('emits overlapping frames at hop intervals across arbitrary chunk sizes', () => {
    const frames: Frame[] = [];
    const f = new Framer(1000, 8, 4, (fr) => frames.push(fr));
    const data = Float32Array.from({ length: 20 }, (_, i) => i);
    for (let i = 0; i < data.length; i += 3) f.push(data.subarray(i, i + 3));
    expect(frames.map((fr) => fr.samples[0])).toEqual([0, 4, 8, 12]);
    expect(Array.from(frames[1].samples)).toEqual([4, 5, 6, 7, 8, 9, 10, 11]);
  });
});

describe('default pipeline end-to-end', () => {
  it('detects pitch, note and formants from a sung vowel', () => {
    const sr = 48000;
    const pipeline = createDefaultPipeline();
    const results: any[] = [];
    pipeline.onFeatures((f) => results.push(f));
    const framer = new Framer(sr, 2048, 1024, (fr) => pipeline.process(fr));
    const x = synthVowel({ f0: 261.63, formants: VOWELS.a }, sr, 0.5);
    for (let i = 0; i < x.length; i += 128) framer.push(x.subarray(i, i + 128));

    const voiced = results.filter((r) => r.pitch?.voiced);
    expect(voiced.length).toBeGreaterThan(results.length * 0.8);
    const last = voiced.at(-1);
    expect(last.pitch.note).toBe('C4');
    expect(Math.abs(last.pitch.cents)).toBeLessThan(5);
    expect(last.formants.frequencies.length).toBeGreaterThanOrEqual(2);
    expect(last.vocalTract.areas.length).toBeGreaterThan(5);
  });

  it('reports silence as unvoiced', () => {
    const pipeline = createDefaultPipeline();
    const f = pipeline.process({ samples: new Float32Array(2048), sampleRate: 48000, time: 0, index: 0 });
    expect(f.pitch?.voiced).toBe(false);
    expect(f.formants).toBeUndefined();
  });
});
