import type { Features, Frame, Visualizer } from '../core/types';
import { midiToName } from '../dsp/music';
import { centsColor, Surface, THEME } from './canvas';

interface Point {
  t: number;
  midi: number; // 실수 MIDI (센트 포함)
  cents: number;
}

/**
 * 시간-음정 그래프. 가로=시간, 세로=반음 단위 음높이.
 * 평균율 음 위치에 가로선을 그리고, 궤적은 음정 정확도(센트)로 색칠한다.
 * 목표 음(target)을 지정하면 그 음 줄을 강조한다 — 이후 악보/MIDI 가이드 트랙 연결 지점.
 */
export class PitchTrackView implements Visualizer {
  readonly id = 'pitchTrack';
  private surface: Surface;
  private points: Point[] = [];
  private now = 0;
  private center = 60;
  /** 목표 MIDI 음 (없으면 null) */
  target: number | null = null;

  constructor(
    canvas: HTMLCanvasElement,
    private readonly seconds = 8,
    private readonly rangeSemitones = 14,
  ) {
    this.surface = new Surface(canvas);
  }

  push(f: Readonly<Features>, frame: Frame): void {
    this.now = frame.time;
    const p = f.pitch;
    if (p?.voiced) this.points.push({ t: frame.time, midi: p.midi + p.cents / 100, cents: p.cents });
    while (this.points.length && this.points[0].t < this.now - this.seconds) this.points.shift();
  }

  render(): void {
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const labelW = 40;

    // 최근 음정 중앙값을 따라 세로 범위를 천천히 이동
    const recent = this.points.slice(-30).map((p) => p.midi).sort((a, b) => a - b);
    const want = this.target ?? (recent.length ? recent[Math.floor(recent.length / 2)] : this.center);
    this.center += (want - this.center) * 0.05;
    const lo = this.center - this.rangeSemitones / 2;
    const hi = this.center + this.rangeSemitones / 2;
    const y = (m: number) => h - ((m - lo) / (hi - lo)) * h;
    const x = (t: number) => labelW + ((t - (this.now - this.seconds)) / this.seconds) * (w - labelW);

    ctx.font = THEME.font;
    ctx.textAlign = 'right';
    ctx.textBaseline = 'middle';
    for (let m = Math.ceil(lo); m <= Math.floor(hi); m++) {
      const isC = ((m % 12) + 12) % 12 === 0;
      const isTarget = this.target === m;
      ctx.strokeStyle = isTarget ? THEME.accent : isC ? THEME.gridStrong : THEME.grid;
      ctx.lineWidth = isTarget ? 2 : 1;
      ctx.beginPath();
      ctx.moveTo(labelW, y(m));
      ctx.lineTo(w, y(m));
      ctx.stroke();
      ctx.fillStyle = isTarget ? THEME.accent : THEME.text;
      ctx.fillText(midiToName(m), labelW - 6, y(m));
    }
    ctx.lineWidth = 1;

    // 궤적: 간격이 0.1초 이상 벌어지면 선을 끊는다
    ctx.lineWidth = 3;
    ctx.lineCap = 'round';
    for (let i = 1; i < this.points.length; i++) {
      const a = this.points[i - 1];
      const b = this.points[i];
      if (b.t - a.t > 0.1) continue;
      ctx.strokeStyle = centsColor(b.cents);
      ctx.beginPath();
      ctx.moveTo(x(a.t), y(a.midi));
      ctx.lineTo(x(b.t), y(b.midi));
      ctx.stroke();
    }
    ctx.lineWidth = 1;
    ctx.textBaseline = 'alphabetic';
  }

  reset(): void {
    this.points = [];
  }
}
