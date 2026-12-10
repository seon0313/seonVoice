/**
 * 간단한 소스-필터 모음 합성기 (테스트·데모용 기준 신호).
 * 성대 음원(Rosenberg 펄스) → 포먼트 공명기 직렬 연결 → 입술 방사(1차 미분).
 * 정답(F0, 포먼트)을 알고 있으므로 분석기 검증에 쓴다.
 */
export interface VowelSpec {
  f0: number;
  formants: number[];
  bandwidths?: number[];
  /** 성문 열림 비율 (Open Quotient, 0..1) */
  openQuotient?: number;
  vibratoHz?: number;
  vibratoCents?: number;
}

export const VOWELS: Record<string, number[]> = {
  a: [730, 1090, 2440, 3400],
  i: [270, 2290, 3010, 3700],
  u: [300, 870, 2240, 3300],
  e: [530, 1840, 2480, 3500],
  o: [570, 840, 2410, 3300],
};

export function synthVowel(spec: VowelSpec, sampleRate: number, seconds: number): Float32Array {
  const n = Math.round(seconds * sampleRate);
  const oq = spec.openQuotient ?? 0.6;
  const tp = oq * 0.66; // 열림 구간 중 상승 비율
  const src = new Float64Array(n);
  let phase = 0;
  for (let i = 0; i < n; i++) {
    const t = i / sampleRate;
    const vib = spec.vibratoHz ? Math.pow(2, ((spec.vibratoCents ?? 50) / 1200) * Math.sin(2 * Math.PI * spec.vibratoHz * t)) : 1;
    phase += (spec.f0 * vib) / sampleRate;
    phase -= Math.floor(phase);
    let g = 0;
    if (phase < tp) g = 0.5 * (1 - Math.cos((Math.PI * phase) / tp));
    else if (phase < oq) g = Math.cos((Math.PI / 2) * ((phase - tp) / (oq - tp)));
    src[i] = g;
  }
  // 성문 체적속도의 미분 (입술 방사 근사 포함)
  let y = new Float64Array(n);
  for (let i = 1; i < n; i++) y[i] = src[i] - src[i - 1];

  spec.formants.forEach((f, idx) => {
    const bw = spec.bandwidths?.[idx] ?? 60 + 20 * idx;
    const r = Math.exp((-Math.PI * bw) / sampleRate);
    const c = 2 * r * Math.cos((2 * Math.PI * f) / sampleRate);
    const d = -r * r;
    const gain = 1 - c - d; // DC 이득 1
    const out = new Float64Array(n);
    for (let i = 0; i < n; i++) {
      out[i] = gain * y[i] + c * (i > 0 ? out[i - 1] : 0) + d * (i > 1 ? out[i - 2] : 0);
    }
    y = out;
  });

  let peak = 0;
  for (let i = 0; i < n; i++) peak = Math.max(peak, Math.abs(y[i]));
  const outF = new Float32Array(n);
  for (let i = 0; i < n; i++) outF[i] = (0.5 * y[i]) / (peak || 1);
  return outF;
}
