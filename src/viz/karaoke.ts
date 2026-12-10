import type { Visualizer } from '../core/types';
import type { Guidance } from '../karaoke/coach';
import { notesBetween, type MelodyTrack } from '../karaoke/melody';
import { midiToName } from '../dsp/music';
import { Surface, THEME } from './canvas';

/**
 * 노래방 음정 막대: 오른쪽에서 왼쪽으로 흘러오는 가이드 음 + 내 음정 궤적 + 실시간 안내.
 * 세로 = 음높이(반음), 가로 = 시간 (현재 위치는 왼쪽 30% 지점).
 */
export class KaraokeView implements Visualizer {
  readonly id = 'karaoke';
  private surface: Surface;
  private trail: { t: number; midi: number; ok: boolean }[] = [];
  private guidance: Guidance | null = null;
  private center = 64;
  track: MelodyTrack | null = null;
  transpose = 0;

  constructor(
    canvas: HTMLCanvasElement,
    private readonly now: () => number,
    private readonly pastSec = 2.5,
    private readonly futureSec = 5,
  ) {
    this.surface = new Surface(canvas);
  }

  pushGuidance(t: number, g: Guidance): void {
    this.guidance = g;
    if (Number.isFinite(g.displayMidi)) this.trail.push({ t, midi: g.displayMidi, ok: g.state === 'ok' });
    while (this.trail.length && this.trail[0].t < t - this.pastSec - 0.5) this.trail.shift();
    // 되감기 대응
    if (this.trail.length && this.trail[this.trail.length - 1].t < t - 1) this.trail = [];
  }

  render(): void {
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const t = this.now();
    const nowX = w * 0.3;
    const pxPerSec = (w - nowX) / this.futureSec;
    const x = (time: number) => nowX + (time - t) * pxPerSec;

    const visible = this.track ? notesBetween(this.track, t - this.pastSec, t + this.futureSec) : [];
    if (visible.length) {
      const mids = visible.map((n) => n.midi + this.transpose);
      const want = (Math.min(...mids) + Math.max(...mids)) / 2;
      this.center += (want - this.center) * 0.04;
    }
    const range = 16;
    const lo = this.center - range / 2;
    const y = (m: number) => h - ((m - lo) / range) * h;
    const rowH = h / range;

    ctx.font = THEME.font;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    for (let m = Math.ceil(lo); m <= lo + range; m++) {
      ctx.strokeStyle = ((m % 12) + 12) % 12 === 0 ? THEME.gridStrong : THEME.grid;
      ctx.beginPath();
      ctx.moveTo(0, y(m));
      ctx.lineTo(w, y(m));
      ctx.stroke();
      ctx.fillStyle = THEME.text;
      ctx.fillText(midiToName(m), 4, y(m));
    }

    // 가이드 막대
    const current = this.guidance?.target;
    for (const n of visible) {
      const m = n.midi + this.transpose;
      const active = current && Math.abs(current.start - n.start) < 1e-6;
      ctx.fillStyle = active ? (this.guidance?.state === 'ok' ? THEME.good : THEME.accent) : n.end < t ? '#3a4152' : '#56607a';
      const x0 = x(n.start);
      const x1 = x(n.end);
      roundRect(ctx, x0, y(m) - rowH * 0.38, Math.max(3, x1 - x0 - 2), rowH * 0.76, 4);
    }

    // 내 음정 궤적
    ctx.lineWidth = 3;
    ctx.lineCap = 'round';
    for (let i = 1; i < this.trail.length; i++) {
      const a = this.trail[i - 1];
      const b = this.trail[i];
      if (b.t - a.t > 0.12) continue;
      ctx.strokeStyle = b.ok ? THEME.good : THEME.warn;
      ctx.beginPath();
      ctx.moveTo(x(a.t), y(a.midi));
      ctx.lineTo(x(b.t), y(b.midi));
      ctx.stroke();
    }
    ctx.lineWidth = 1;

    // 현재 위치선
    ctx.strokeStyle = THEME.textStrong;
    ctx.beginPath();
    ctx.moveTo(nowX, 0);
    ctx.lineTo(nowX, h);
    ctx.stroke();

    this.drawGuidance(ctx, w, nowX, y);
    ctx.textBaseline = 'alphabetic';
  }

  private drawGuidance(ctx: CanvasRenderingContext2D, w: number, nowX: number, y: (m: number) => number): void {
    const g = this.guidance;
    if (!g) return;
    // 현재 음정 점
    if (Number.isFinite(g.displayMidi)) {
      ctx.fillStyle = g.state === 'ok' ? THEME.good : THEME.warn;
      ctx.beginPath();
      ctx.arc(nowX, y(g.displayMidi), 7, 0, Math.PI * 2);
      ctx.fill();
    }
    const label: Record<string, [string, string]> = {
      up: ['▲ 올려요', THEME.warn],
      down: ['▼ 내려요', THEME.bad],
      ok: ['● 좋아요', THEME.good],
      silent: ['♪ 불러요', THEME.text],
      rest: ['쉬는 구간', THEME.gridStrong],
    };
    const [text, color] = label[g.state];
    ctx.textAlign = 'right';
    ctx.fillStyle = color;
    ctx.font = '700 28px system-ui, "Noto Sans KR", sans-serif';
    ctx.fillText(text, w - 14, 26);
    ctx.font = THEME.font;
    ctx.fillStyle = THEME.textStrong;
    const detail = Number.isFinite(g.diffCents) ? `${g.diffCents > 0 ? '+' : ''}${g.diffCents.toFixed(0)}¢ · ` : '';
    ctx.fillText(`${detail}목표 ${g.target ? midiToName(g.target.midi) : '—'} · 점수 ${g.score}`, w - 14, 52);
  }

  reset(): void {
    this.trail = [];
    this.guidance = null;
  }
}

function roundRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number): void {
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, Math.min(r, w / 2, h / 2));
  ctx.fill();
}
