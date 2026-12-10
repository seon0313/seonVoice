import type { Features, Visualizer } from '../core/types';
import { centsColor, Surface, THEME } from './canvas';

/** 현재 음이름 + 센트 바늘 + Hz/레벨 표시 */
export class TunerView implements Visualizer {
  readonly id = 'tuner';
  private surface: Surface;
  private shownCents = 0;

  constructor(canvas: HTMLCanvasElement) {
    this.surface = new Surface(canvas);
  }

  render(f: Readonly<Features> | null): void {
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const p = f?.pitch;
    const cx = w / 2;

    // 센트 눈금
    const scaleY = h * 0.78;
    const half = w * 0.42;
    ctx.strokeStyle = THEME.gridStrong;
    ctx.fillStyle = THEME.text;
    ctx.font = THEME.font;
    ctx.textAlign = 'center';
    for (let c = -50; c <= 50; c += 10) {
      const x = cx + (c / 50) * half;
      const major = c % 50 === 0 || c === 0;
      ctx.beginPath();
      ctx.moveTo(x, scaleY - (major ? 14 : 7));
      ctx.lineTo(x, scaleY);
      ctx.stroke();
      if (major) ctx.fillText(`${c > 0 ? '+' : ''}${c}`, x, scaleY + 16);
    }
    ctx.fillStyle = 'rgba(60,207,142,0.12)';
    ctx.fillRect(cx - (10 / 50) * half, scaleY - 20, (20 / 50) * half, 20);

    if (p?.voiced) {
      this.shownCents += (p.cents - this.shownCents) * 0.35;
      const color = centsColor(p.cents);
      ctx.fillStyle = color;
      ctx.font = `600 ${Math.round(h * 0.36)}px system-ui, sans-serif`;
      ctx.fillText(p.note, cx, h * 0.45);
      const x = cx + (Math.max(-50, Math.min(50, this.shownCents)) / 50) * half;
      ctx.strokeStyle = color;
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(x, scaleY - 26);
      ctx.lineTo(x, scaleY + 2);
      ctx.stroke();
      ctx.lineWidth = 1;
      ctx.font = THEME.font;
      ctx.fillStyle = THEME.textStrong;
      ctx.textAlign = 'left';
      ctx.fillText(`${p.f0.toFixed(1)} Hz`, 10, 18);
      ctx.textAlign = 'right';
      ctx.fillText(`${p.cents >= 0 ? '+' : ''}${p.cents.toFixed(0)} cent`, w - 10, 18);
    } else {
      ctx.fillStyle = THEME.gridStrong;
      ctx.font = `600 ${Math.round(h * 0.3)}px system-ui, sans-serif`;
      ctx.fillText('—', cx, h * 0.45);
    }

    // 입력 레벨 바
    const db = f?.level?.db ?? -120;
    const frac = Math.max(0, Math.min(1, (db + 70) / 70));
    ctx.fillStyle = THEME.grid;
    ctx.fillRect(10, h - 8, w - 20, 4);
    ctx.fillStyle = db > -3 ? THEME.bad : THEME.accent;
    ctx.fillRect(10, h - 8, (w - 20) * frac, 4);
  }
}
