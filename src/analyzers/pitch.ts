import { decimate } from '../dsp/basic';
import { nearestNote } from '../dsp/music';
import { yin } from '../dsp/yin';
import type { Analyzer, Features, Frame, PitchFeature } from '../core/types';

export interface PitchOptions {
  minHz: number;
  maxHz: number;
  yinThreshold: number;
  /** 이 값 미만의 confidence는 무성으로 처리 */
  minConfidence: number;
  /** 이 레벨(dBFS) 미만은 무성으로 처리 */
  gateDb: number;
  a4: number;
}

export const DEFAULT_PITCH_OPTIONS: PitchOptions = {
  minHz: 60, // 남성 저음
  maxHz: 1400, // 소프라노 고음 (F6 근처)
  yinThreshold: 0.15,
  minConfidence: 0.75,
  gateDb: -50,
  a4: 440,
};

/** 프레임 → 기본주파수/음이름/센트. 연산량을 줄이려고 ~22kHz 이상으로 다운샘플해 YIN을 돌린다. */
export class PitchAnalyzer implements Analyzer<'pitch'> {
  readonly id = 'pitch' as const;
  readonly requires = ['level'] as const;
  readonly options: PitchOptions;

  constructor(options: Partial<PitchOptions> = {}) {
    this.options = { ...DEFAULT_PITCH_OPTIONS, ...options };
  }

  analyze(frame: Frame, features: Readonly<Features>): PitchFeature {
    const o = this.options;
    const factor = Math.max(1, Math.floor(frame.sampleRate / 22000));
    const x = decimate(frame.samples, factor);
    const sr = frame.sampleRate / factor;
    const { f0, confidence } = yin(x, sr, { minHz: o.minHz, maxHz: o.maxHz, threshold: o.yinThreshold });
    const loudEnough = (features.level?.db ?? 0) >= o.gateDb;
    const voiced = loudEnough && confidence >= o.minConfidence && Number.isFinite(f0) && f0 >= o.minHz && f0 <= o.maxHz;
    if (!voiced) return { voiced: false, f0: NaN, confidence, note: '', midi: NaN, cents: NaN };
    const n = nearestNote(f0, o.a4);
    return { voiced, f0, confidence, note: n.name, midi: n.midi, cents: n.cents };
  }
}
