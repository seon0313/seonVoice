/**
 * Kelly-Lochbaum 음향관 시뮬레이터 (압력파, 구간당 왕복 1샘플 지연).
 * LPC 규약과 독립적인 물리 모델이므로, 성도 단면적 역추정의 정답 신호를 만드는 데 쓴다.
 * 나중에 분석-합성(analysis-by-synthesis) 역추정의 렌더러로 확장할 수 있다.
 */
export interface TubeOptions {
  /** 성문 쪽 반사계수 (닫힌 성문 = 1, 손실이 클수록 작아짐) */
  glottisReflection?: number;
  /** 입술 쪽 반사계수 (열린 끝 = -1). Wakita 모델은 손실이 성문 쪽에만 있다고 가정한다 */
  lipsReflection?: number;
}

export function simulateTube(areasGlottisToLips: ArrayLike<number>, input: ArrayLike<number>, opts: TubeOptions = {}): Float32Array {
  const rG = opts.glottisReflection ?? 0.7;
  const rL = opts.lipsReflection ?? -1;
  const N = areasGlottisToLips.length;
  const r = new Float64Array(Math.max(0, N - 1));
  for (let j = 0; j < N - 1; j++) {
    const a = areasGlottisToLips[j];
    const b = areasGlottisToLips[j + 1];
    r[j] = (a - b) / (a + b);
  }
  let bDelayed = new Float64Array(N); // 각 구간 왼쪽 끝에 도착하는 후진파
  const f = new Float64Array(N);
  const bNew = new Float64Array(N);
  const y = new Float32Array(input.length);
  for (let n = 0; n < input.length; n++) {
    f[0] = input[n] + rG * bDelayed[0];
    for (let j = 0; j < N - 1; j++) {
      const bIn = bDelayed[j + 1];
      f[j + 1] = (1 + r[j]) * f[j] - r[j] * bIn;
      bNew[j] = r[j] * f[j] + (1 - r[j]) * bIn;
    }
    y[n] = (1 - rL) * f[N - 1]; // 입술에서 나가는 체적속도 ∝ (압력 전진파 - 후진파)
    bNew[N - 1] = rL * f[N - 1];
    const t = bDelayed;
    bDelayed = Float64Array.from(bNew);
    bNew.set(t);
  }
  return y;
}
