import { parabolicPeak } from './basic';

export interface YinOptions {
  minHz: number;
  maxHz: number;
  /** CMNDF 임계값. 작을수록 엄격 (보통 0.1~0.2) */
  threshold: number;
}

export interface YinResult {
  f0: number; // NaN이면 무성
  /** 1 - CMNDF 최소값 (0..1) */
  confidence: number;
}

/**
 * YIN 기본주파수 추정 (de Cheveigné & Kawahara, 2002).
 * 나중에 PESTO / SwiftF0 같은 신경망 추정기로 교체할 수 있도록 같은 결과 타입을 유지한다.
 */
export function yin(x: Float32Array, sampleRate: number, opts: YinOptions): YinResult {
  const tauMin = Math.max(2, Math.floor(sampleRate / opts.maxHz));
  const tauMax = Math.min(Math.floor(x.length / 2), Math.ceil(sampleRate / opts.minHz));
  const w = x.length - tauMax;
  if (tauMax <= tauMin || w <= 0) return { f0: NaN, confidence: 0 };

  // 1) 차분 함수 + 2) 누적 평균 정규화 (CMNDF)
  const d = new Float32Array(tauMax + 1);
  d[0] = 1;
  let running = 0;
  for (let tau = 1; tau <= tauMax; tau++) {
    let s = 0;
    for (let i = 0; i < w; i++) {
      const diff = x[i] - x[i + tau];
      s += diff * diff;
    }
    running += s;
    d[tau] = running > 0 ? (s * tau) / running : 1;
  }

  // 3) 임계값 아래 첫 극소 (없으면 전역 최소)
  let best = -1;
  for (let tau = tauMin; tau <= tauMax; tau++) {
    if (d[tau] < opts.threshold) {
      while (tau + 1 <= tauMax && d[tau + 1] < d[tau]) tau++;
      best = tau;
      break;
    }
  }
  if (best < 0) {
    let minVal = Infinity;
    for (let tau = tauMin; tau <= tauMax; tau++) {
      if (d[tau] < minVal) {
        minVal = d[tau];
        best = tau;
      }
    }
  }

  // 4) 포물선 보간
  let tauRefined = best;
  let val = d[best];
  if (best > tauMin && best < tauMax) {
    const p = parabolicPeak(d[best - 1], d[best], d[best + 1]);
    tauRefined = best + p.offset;
    val = p.value;
  }
  const confidence = Math.max(0, Math.min(1, 1 - val));
  return { f0: sampleRate / tauRefined, confidence };
}
