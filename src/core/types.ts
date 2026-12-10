/**
 * seonVoice 핵심 타입.
 *
 * 데이터 흐름:
 *   AudioSource ──(Frame)──▶ Pipeline ──▶ Analyzer들 (의존 순서대로) ──(Features)──▶ Visualizer들
 *
 * - Analyzer: 한 프레임을 받아 Features의 자기 키를 채운다. 다른 Analyzer 결과에 의존할 수 있다.
 * - Visualizer: 매 animation frame마다 최신 Features로 화면을 그린다. (분석과 렌더링은 분리)
 */

/** 분석 단위 한 프레임. samples는 원본 샘플레이트의 모노 신호. */
export interface Frame {
  samples: Float32Array;
  sampleRate: number;
  /** 스트림 시작 기준 프레임 끝 시각(초) */
  time: number;
  index: number;
}

export interface LevelFeature {
  rms: number;
  /** dBFS */
  db: number;
}

export interface SpectrumFeature {
  /** 크기 스펙트럼 (dB), 길이 = fftSize/2 */
  magnitudesDb: Float32Array;
  binHz: number;
}

export interface PitchFeature {
  voiced: boolean;
  /** 기본주파수 Hz (unvoiced면 NaN) */
  f0: number;
  /** 0..1, 높을수록 주기성이 뚜렷함 */
  confidence: number;
  /** 12평균율 기준 가장 가까운 음 */
  note: string;
  midi: number;
  /** 가장 가까운 음에서의 편차 (-50..+50 cent) */
  cents: number;
}

export interface FormantFeature {
  /** 포먼트 주파수 Hz (낮은 순) */
  frequencies: number[];
  /** LPC 스펙트럼 포락선 dB (시각화용) */
  envelopeDb: Float32Array;
  envelopeBinHz: number;
}

export interface VocalTractFeature {
  /**
   * 성도 단면적 (상대값, 최대=1). index 0 = 성문(glottis) 쪽, 마지막 = 입술(lips) 쪽.
   * Wakita(1973) 무손실 음향관 모델로 LPC 반사계수에서 추정한 근사치.
   */
  areas: Float32Array;
  /** 관 모델 가정 성도 길이(cm) */
  lengthCm: number;
  /** 성문 끝 경계 반사계수 (1에 가까울수록 성문이 닫힌 쪽으로 해석) — 참고용 */
  glottalReflection: number;
}

/**
 * 모든 Analyzer 결과가 모이는 곳.
 * 새 Analyzer를 추가할 때 여기에 키를 추가한다. (예: glottal, register, inversion …)
 */
export interface Features {
  level?: LevelFeature;
  spectrum?: SpectrumFeature;
  pitch?: PitchFeature;
  formants?: FormantFeature;
  vocalTract?: VocalTractFeature;
}

export type FeatureKey = keyof Features;

export interface Analyzer<K extends FeatureKey = FeatureKey> {
  /** 이 Analyzer가 채우는 Features 키 */
  readonly id: K;
  /** 먼저 계산되어 있어야 하는 키 */
  readonly requires: readonly FeatureKey[];
  analyze(frame: Frame, features: Readonly<Features>): Features[K] | undefined;
  /** 스트림이 바뀔 때 내부 상태 초기화 */
  reset?(): void;
}

export interface Visualizer {
  readonly id: string;
  /** 분석 프레임마다 호출 (히스토리 누적용, 선택) */
  push?(features: Readonly<Features>, frame: Frame): void;
  /** requestAnimationFrame마다 호출 */
  render(latest: Readonly<Features> | null): void;
  reset?(): void;
}
