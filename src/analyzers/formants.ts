import { applyWindow, decimate, hann, preEmphasis } from '../dsp/basic';
import { formantsFromEnvelope, lpc, lpcEnvelopeDb } from '../dsp/lpc';
import type { Analyzer, Features, FormantFeature, Frame } from '../core/types';

export interface FormantOptions {
  /** LPC 분석 샘플레이트 목표. 성인 성도 길이(~17cm)에서 0~5.5kHz에 포먼트 5개 정도 */
  targetRate: number;
  /** LPC 차수. 보통 2 + fs/1000 */
  order?: number;
  /** 분석에 쓸 프레임 뒤쪽 길이(초) — 너무 길면 모음 전이가 뭉개진다 */
  windowSec: number;
}

export const DEFAULT_FORMANT_OPTIONS: FormantOptions = { targetRate: 11025, windowSec: 0.03 };

/**
 * LPC 포먼트 분석. 반사계수도 함께 노출해 VocalTractAnalyzer가 재사용한다.
 * 주의: F0가 높으면(여성 고음) 배음 간격이 넓어 포먼트 추정이 부정확해진다 — UI에서 신뢰도 표시 필요.
 */
export class FormantAnalyzer implements Analyzer<'formants'> {
  readonly id = 'formants' as const;
  readonly requires = ['pitch'] as const;
  readonly options: FormantOptions;
  /** 마지막 유성 프레임의 전처리된(다운샘플·프리엠퍼시스·창) 신호 — vocalTract에서 재사용 */
  lastPrepared: { samples: Float32Array; sampleRate: number } | null = null;

  constructor(options: Partial<FormantOptions> = {}) {
    this.options = { ...DEFAULT_FORMANT_OPTIONS, ...options };
  }

  analyze(frame: Frame, features: Readonly<Features>): FormantFeature | undefined {
    this.lastPrepared = null;
    if (!features.pitch?.voiced) return undefined;
    const factor = Math.max(1, Math.round(frame.sampleRate / this.options.targetRate));
    const sr = frame.sampleRate / factor;
    const n = Math.min(frame.samples.length, Math.round(this.options.windowSec * frame.sampleRate));
    const seg = frame.samples.subarray(frame.samples.length - n);
    const x = decimate(seg, factor);
    const order = this.options.order ?? Math.round(2 + sr / 1000);
    const xw = applyWindow(preEmphasis(x), hann(x.length));
    const { a, error } = lpc(xw, order);
    const nfft = 512;
    const env = lpcEnvelopeDb(a, error, nfft);
    const binHz = sr / nfft;
    this.lastPrepared = { samples: xw, sampleRate: sr };
    return {
      frequencies: formantsFromEnvelope(env, binHz, { maxHz: sr / 2 - 100 }),
      envelopeDb: env,
      envelopeBinHz: binHz,
    };
  }
}
