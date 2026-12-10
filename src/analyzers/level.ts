import { rms, toDb } from '../dsp/basic';
import type { Analyzer, LevelFeature } from '../core/types';

export class LevelAnalyzer implements Analyzer<'level'> {
  readonly id = 'level' as const;
  readonly requires = [] as const;
  analyze(frame: { samples: Float32Array }): LevelFeature {
    const r = rms(frame.samples);
    return { rms: r, db: toDb(r) };
  }
}
