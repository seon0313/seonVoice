/** 기본 신호처리 유틸리티 */

export function rms(x: ArrayLike<number>): number {
  let s = 0;
  for (let i = 0; i < x.length; i++) s += x[i] * x[i];
  return Math.sqrt(s / Math.max(1, x.length));
}

export function toDb(amplitude: number, floor = -120): number {
  return amplitude > 0 ? Math.max(floor, 20 * Math.log10(amplitude)) : floor;
}

const windowCache = new Map<number, Float32Array>();
export function hann(n: number): Float32Array {
  let w = windowCache.get(n);
  if (!w) {
    w = new Float32Array(n);
    for (let i = 0; i < n; i++) w[i] = 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (n - 1));
    windowCache.set(n, w);
  }
  return w;
}

export function applyWindow(x: Float32Array, w: Float32Array): Float32Array {
  const out = new Float32Array(x.length);
  for (let i = 0; i < x.length; i++) out[i] = x[i] * w[i];
  return out;
}

/** y[n] = x[n] - a·x[n-1]. 성대 음원의 -12dB/oct 경사와 입술 방사 특성을 보정한다. */
export function preEmphasis(x: Float32Array, a = 0.97): Float32Array {
  const out = new Float32Array(x.length);
  out[0] = x[0];
  for (let i = 1; i < x.length; i++) out[i] = x[i] - a * x[i - 1];
  return out;
}

const firCache = new Map<number, Float32Array>();
/** factor배 다운샘플 (윈도우드 sinc 저역통과 후 솎아내기). */
export function decimate(x: Float32Array, factor: number): Float32Array {
  if (factor <= 1) return x;
  let h = firCache.get(factor);
  if (!h) {
    const taps = 16 * factor + 1;
    const fc = 0.45 / factor; // 정규화 차단주파수 (나이퀴스트 직전)
    h = new Float32Array(taps);
    const m = (taps - 1) / 2;
    let sum = 0;
    for (let i = 0; i < taps; i++) {
      const t = i - m;
      const sinc = t === 0 ? 2 * fc : Math.sin(2 * Math.PI * fc * t) / (Math.PI * t);
      const win = 0.42 - 0.5 * Math.cos((2 * Math.PI * i) / (taps - 1)) + 0.08 * Math.cos((4 * Math.PI * i) / (taps - 1));
      h[i] = sinc * win;
      sum += h[i];
    }
    for (let i = 0; i < taps; i++) h[i] /= sum;
    firCache.set(factor, h);
  }
  const m = (h.length - 1) / 2;
  const outLen = Math.floor(x.length / factor);
  const out = new Float32Array(outLen);
  for (let o = 0; o < outLen; o++) {
    const c = o * factor;
    let acc = 0;
    for (let k = 0; k < h.length; k++) {
      const idx = c + k - m;
      if (idx >= 0 && idx < x.length) acc += h[k] * x[idx];
    }
    out[o] = acc;
  }
  return out;
}

/** 극대값 주변 3점 포물선 보간: 정점의 (분수 오프셋, 값) */
export function parabolicPeak(ym1: number, y0: number, yp1: number): { offset: number; value: number } {
  const denom = ym1 - 2 * y0 + yp1;
  if (denom === 0) return { offset: 0, value: y0 };
  const offset = (0.5 * (ym1 - yp1)) / denom;
  return { offset, value: y0 - 0.25 * (ym1 - yp1) * offset };
}
