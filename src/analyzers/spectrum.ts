import { applyWindow, hann, toDb } from '../dsp/basic';
import { magnitudeSpectrum } from '../dsp/fft';
import type { Analyzer, Frame, SpectrumFeature } from '../core/types';

export class SpectrumAnalyzer implements Analyzer<'spectrum'> {
  readonly id = 'spectrum' as const;
  readonly requires = [] as const;

  analyze(frame: Frame): SpectrumFeature {
    const n = frame.samples.length;
    const mag = magnitudeSpectrum(applyWindow(frame.samples, hann(n)));
    const norm = 2 / n;
    const db = new Float32Array(mag.length);
    for (let i = 0; i < mag.length; i++) db[i] = toDb(mag[i] * norm);
    return { magnitudesDb: db, binHz: frame.sampleRate / n };
  }
}
