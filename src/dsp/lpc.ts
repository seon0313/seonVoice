import { parabolicPeak } from './basic';
import { fft } from './fft';

export interface LpcResult {
  /** A(z) = 1 + a[1]z^-1 + … + a[p]z^-p 의 계수 (a[0] = 1) */
  a: Float64Array;
  /** 반사계수 k[1..p] (PARCOR). 저장은 0-based: k[0] = k_1 */
  k: Float64Array;
  /** 예측 오차 에너지 */
  error: number;
}

export function autocorrelation(x: ArrayLike<number>, maxLag: number): Float64Array {
  const r = new Float64Array(maxLag + 1);
  for (let lag = 0; lag <= maxLag; lag++) {
    let s = 0;
    for (let i = lag; i < x.length; i++) s += x[i] * x[i - lag];
    r[lag] = s;
  }
  return r;
}

/**
 * 자기상관법 + Levinson-Durbin 재귀.
 * 반사계수 부호 규약: a_i^(i) = k_i  (즉 A(z)의 i차 계수가 k_i).
 */
export function lpc(x: ArrayLike<number>, order: number): LpcResult {
  const r = autocorrelation(x, order);
  r[0] *= 1 + 1e-9; // 무음 대비 약간의 정규화 (white noise correction)
  const a = new Float64Array(order + 1);
  const k = new Float64Array(order);
  a[0] = 1;
  let err = r[0];
  if (err <= 0) return { a, k, error: 0 };
  const tmp = new Float64Array(order + 1);
  for (let i = 1; i <= order; i++) {
    let acc = r[i];
    for (let j = 1; j < i; j++) acc += a[j] * r[i - j];
    const ki = -acc / err;
    k[i - 1] = ki;
    tmp.set(a);
    for (let j = 1; j < i; j++) a[j] = tmp[j] + ki * tmp[i - j];
    a[i] = ki;
    err *= 1 - ki * ki;
    if (err <= 0) break;
  }
  return { a, k, error: err };
}

/** LPC 합성필터 1/A(z) 의 주파수 응답 (dB), 길이 nfft/2 */
export function lpcEnvelopeDb(a: Float64Array, gain: number, nfft = 512): Float32Array {
  const re = new Float64Array(nfft);
  const im = new Float64Array(nfft);
  for (let i = 0; i < a.length && i < nfft; i++) re[i] = a[i];
  fft(re, im);
  const out = new Float32Array(nfft / 2);
  const g = Math.sqrt(Math.max(gain, 1e-20));
  for (let i = 0; i < nfft / 2; i++) {
    const mag = Math.hypot(re[i], im[i]);
    out[i] = 20 * Math.log10(g / Math.max(mag, 1e-12));
  }
  return out;
}

/** 포락선 극대점에서 포먼트 후보 추출 */
export function formantsFromEnvelope(
  envDb: Float32Array,
  binHz: number,
  opts: { minHz?: number; maxHz?: number; max?: number } = {},
): number[] {
  const { minHz = 90, maxHz = Infinity, max = 5 } = opts;
  const out: number[] = [];
  for (let i = 1; i < envDb.length - 1 && out.length < max; i++) {
    if (envDb[i] > envDb[i - 1] && envDb[i] >= envDb[i + 1]) {
      const p = parabolicPeak(envDb[i - 1], envDb[i], envDb[i + 1]);
      const hz = (i + p.offset) * binHz;
      if (hz >= minHz && hz <= maxHz) out.push(hz);
    }
  }
  return out;
}

/**
 * Wakita(1973) 무손실 음향관 모델: 반사계수 → 구간별 단면적.
 *
 * p차 LPC는 p개 구간의 관으로 해석된다 (구간당 왕복 1샘플 → 구간 길이 c/(2·fs)).
 *  - k[0..p-2]: 입술 쪽부터 센 구간 경계의 반사계수. s_{i+2} = s_{i+1}·(1 - k[i])/(1 + k[i])
 *  - k[p-1]: 성문 끝 경계의 반사계수 (구간이 아님)
 * 이 규약은 Kelly-Lochbaum 시뮬레이터(tube.ts)로 만든 신호에서 검증했다 (tests/dsp.test.ts).
 *
 * 반환: index 0 = 성문 쪽, 마지막 = 입술 쪽, 최대값 1로 정규화.
 */
export function areaFunction(k: ArrayLike<number>): Float32Array {
  const p = k.length;
  const lipsToGlottis = new Float64Array(p);
  lipsToGlottis[0] = 1;
  for (let i = 0; i < p - 1; i++) {
    const ki = Math.max(-0.999, Math.min(0.999, k[i]));
    lipsToGlottis[i + 1] = lipsToGlottis[i] * ((1 - ki) / (1 + ki));
  }
  const areas = new Float32Array(p);
  let maxA = 0;
  for (let i = 0; i < p; i++) {
    const v = lipsToGlottis[p - 1 - i];
    areas[i] = v;
    if (v > maxA) maxA = v;
  }
  if (maxA > 0) for (let i = 0; i < p; i++) areas[i] /= maxA;
  return areas;
}

/** 성도 길이(m)에 맞는 관 구간 수 = LPC 차수 (Wakita): p = 2·L·fs / c */
export function sectionsForLength(lengthM: number, sampleRate: number, soundSpeed = 350): number {
  return Math.max(2, Math.round((2 * lengthM * sampleRate) / soundSpeed));
}
