import { areaFunction, lpc, sectionsForLength } from '../dsp/lpc';
import type { Analyzer, VocalTractFeature } from '../core/types';
import type { FormantAnalyzer } from './formants';

export interface VocalTractOptions {
  /** 가정하는 성도 길이 (성인 남성 ≈ 17cm, 여성 ≈ 14.5cm) */
  lengthCm: number;
  /** 지수 평활 계수 (0=평활 없음, 0.9=매우 느림) */
  smoothing: number;
}

export const DEFAULT_VOCAL_TRACT_OPTIONS: VocalTractOptions = { lengthCm: 17, smoothing: 0.6 };

/**
 * 성도 단면적 근사 (Wakita 1973 LPC 음향관 모델).
 * 1단계 구현 — 이후 신경망 역추정기(SPARC/ARTI-6 계열, 또는 물리 시뮬레이터로 학습한 모델)가
 * 같은 VocalTractFeature를 내놓도록 교체/병행할 수 있다.
 */
export class VocalTractAnalyzer implements Analyzer<'vocalTract'> {
  readonly id = 'vocalTract' as const;
  readonly requires = ['formants'] as const;
  readonly options: VocalTractOptions;
  private smoothed: Float32Array | null = null;

  constructor(
    private readonly formantAnalyzer: FormantAnalyzer,
    options: Partial<VocalTractOptions> = {},
  ) {
    this.options = { ...DEFAULT_VOCAL_TRACT_OPTIONS, ...options };
  }

  analyze(): VocalTractFeature | undefined {
    const prepared = this.formantAnalyzer.lastPrepared;
    if (!prepared) return undefined;
    const sections = sectionsForLength(this.options.lengthCm / 100, prepared.sampleRate);
    const { k } = lpc(prepared.samples, sections);
    const areas = areaFunction(k);
    const s = this.options.smoothing;
    if (!this.smoothed || this.smoothed.length !== areas.length) this.smoothed = areas.slice();
    else for (let i = 0; i < areas.length; i++) this.smoothed[i] = s * this.smoothed[i] + (1 - s) * areas[i];
    return { areas: this.smoothed.slice(), lengthCm: this.options.lengthCm, glottalReflection: k[k.length - 1] };
  }

  reset(): void {
    this.smoothed = null;
  }
}
