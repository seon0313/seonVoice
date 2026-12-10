import type { PitchFeature } from '../core/types';
import { noteAt, type MelodyNote, type MelodyTrack } from './melody';

export type GuidanceState = 'up' | 'down' | 'ok' | 'silent' | 'rest';

export interface Guidance {
  state: GuidanceState;
  /** 목표 대비 편차 (cent, 평활). 양수 = 높게 부름 */
  diffCents: number;
  /** 키 조절 반영된 목표 음 */
  target: MelodyNote | null;
  /** 화면에 그릴 사용자 음정 (옥타브 자유 모드면 목표 옥타브로 옮긴 값) */
  displayMidi: number;
  /** 누적 점수 0..100 */
  score: number;
}

export interface CoachOptions {
  /** 키 조절 (반음). 노래방 키 +2 → 목표 음 +2 */
  transpose: number;
  /** 옥타브 차이 무시 (남자가 여자 노래를 한 옥타브 낮게 불러도 정답 처리) */
  octaveFree: boolean;
  /** 이 범위 안이면 '좋아요' (cent) */
  okCents: number;
  /** 사람 반응/오디오 지연 보정 (초). 사용자는 가이드보다 조금 늦게 부른다 */
  latency: number;
  /** 편차 평활 시간 상수 (초) */
  smoothingSec: number;
}

export const DEFAULT_COACH_OPTIONS: CoachOptions = {
  transpose: 0,
  octaveFree: true,
  okCents: 35,
  latency: 0.12,
  smoothingSec: 0.08,
};

/** 실시간 음정 코치: "올려요 / 내려요 / 좋아요" 판정과 점수 */
export class KaraokeCoach {
  options: CoachOptions;
  private smoothed = NaN;
  private lastTime = NaN;
  private hitTime = 0;
  private judgedTime = 0;

  constructor(public track: MelodyTrack | null = null, options: Partial<CoachOptions> = {}) {
    this.options = { ...DEFAULT_COACH_OPTIONS, ...options };
  }

  update(time: number, pitch: PitchFeature | undefined): Guidance {
    const o = this.options;
    const dt = Number.isFinite(this.lastTime) ? Math.max(0, Math.min(0.2, time - this.lastTime)) : 0;
    this.lastTime = time;
    const raw = this.track ? noteAt(this.track, time - o.latency) : null;
    const target = raw ? { ...raw, midi: raw.midi + o.transpose } : null;

    if (!pitch?.voiced) {
      this.smoothed = NaN;
      if (target) this.judgedTime += dt; // 불러야 하는데 안 부름 → 감점
      return { state: target ? 'silent' : 'rest', diffCents: NaN, target, displayMidi: NaN, score: this.score };
    }
    const sung = pitch.midi + pitch.cents / 100;
    if (!target) {
      this.smoothed = NaN;
      return { state: 'rest', diffCents: NaN, target: null, displayMidi: sung, score: this.score };
    }
    let diff = sung - target.midi;
    if (o.octaveFree) diff -= 12 * Math.round(diff / 12);
    const alpha = o.smoothingSec > 0 && dt > 0 ? 1 - Math.exp(-dt / o.smoothingSec) : 1;
    // 옥타브 경계에서 평활값이 튀지 않도록 큰 변화는 바로 반영
    this.smoothed = Number.isNaN(this.smoothed) || Math.abs(diff - this.smoothed) > 3 ? diff : this.smoothed + alpha * (diff - this.smoothed);
    const cents = this.smoothed * 100;
    const ok = Math.abs(cents) <= o.okCents;
    this.judgedTime += dt;
    if (ok) this.hitTime += dt;
    return {
      state: ok ? 'ok' : cents < 0 ? 'up' : 'down',
      diffCents: cents,
      target,
      displayMidi: target.midi + this.smoothed,
      score: this.score,
    };
  }

  get score(): number {
    return this.judgedTime > 0 ? Math.round((100 * this.hitTime) / this.judgedTime) : 0;
  }

  reset(): void {
    this.smoothed = NaN;
    this.lastTime = NaN;
    this.hitTime = 0;
    this.judgedTime = 0;
  }
}
