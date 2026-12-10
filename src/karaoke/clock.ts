/** 노래방 진행 시각의 출처 (유튜브 플레이어, 오디오 파일, 또는 자유 연습용 스톱워치) */
export interface PlaybackClock {
  /** 곡 시작 기준 현재 시각 (초) */
  now(): number;
  readonly playing: boolean;
}

export class MediaElementClock implements PlaybackClock {
  constructor(private readonly el: HTMLMediaElement) {}
  now(): number {
    return this.el.currentTime;
  }
  get playing(): boolean {
    return !this.el.paused;
  }
}

export class StopwatchClock implements PlaybackClock {
  private startedAt = performance.now();
  now(): number {
    return (performance.now() - this.startedAt) / 1000;
  }
  get playing(): boolean {
    return true;
  }
}

/**
 * 공식 YouTube IFrame Player API를 쓰는 시계.
 * 영상/반주는 유튜브가 재생하고, 우리는 getCurrentTime()으로 진행 시각만 읽는다.
 * (getCurrentTime은 약 250ms 단위로 갱신되므로 사이 시간을 보간한다)
 */
export class YouTubeClock implements PlaybackClock {
  private lastReported = 0;
  private lastWall = performance.now();
  constructor(private readonly player: YT.Player) {}
  now(): number {
    const t = this.player.getCurrentTime?.() ?? 0;
    const wall = performance.now();
    if (t !== this.lastReported) {
      this.lastReported = t;
      this.lastWall = wall;
      return t;
    }
    return this.playing ? t + (wall - this.lastWall) / 1000 : t;
  }
  get playing(): boolean {
    return this.player.getPlayerState?.() === 1;
  }
}
