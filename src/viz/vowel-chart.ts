import type { Features, Visualizer } from '../core/types';
import { Surface, THEME } from './canvas';

/** 한국어 단모음 대략적 F1/F2 (성인 남성 기준, Hz) — 참고 표식 */
const REFERENCE: { label: string; f1: number; f2: number }[] = [
  { label: '아', f1: 750, f2: 1300 },
  { label: '에', f1: 500, f2: 1900 },
  { label: '이', f1: 300, f2: 2250 },
  { label: '오', f1: 450, f2: 850 },
  { label: '우', f1: 330, f2: 900 },
  { label: '으', f1: 350, f2: 1400 },
  { label: '어', f1: 600, f2: 1000 },
];

/** F1–F2 모음 공간 (IPA 모음 사각도 방향: 오른쪽=후설, 아래=개모음). 최근 궤적을 점으로 남긴다. */
export class VowelChartView implements Visualizer {
  readonly id = 'vowelChart';
  private surface: Surface;
  private trail: { f1: number; f2: number }[] = [];

  constructor(canvas: HTMLCanvasElement) {
    this.surface = new Surface(canvas);
  }

  push(f: Readonly<Features>): void {
    const fr = f.formants?.frequencies;
    if (fr && fr.length >= 2) {
      this.trail.push({ f1: fr[0], f2: fr[1] });
      if (this.trail.length > 40) this.trail.shift();
    }
  }

  render(): void {
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const pad = 28;
    // F2: 2600(왼쪽) → 600(오른쪽), F1: 200(위) → 1000(아래)
    const x = (f2: number) => pad + ((2600 - f2) / 2000) * (w - 2 * pad);
    const y = (f1: number) => pad + ((f1 - 200) / 800) * (h - 2 * pad);
    ctx.strokeStyle = THEME.grid;
    ctx.strokeRect(pad, pad, w - 2 * pad, h - 2 * pad);
    ctx.font = THEME.font;
    ctx.fillStyle = THEME.text;
    ctx.textAlign = 'center';
    ctx.fillText('F2 →  (전설 ← → 후설)', w / 2, h - 8);
    ctx.save();
    ctx.translate(12, h / 2);
    ctx.rotate(-Math.PI / 2);
    ctx.fillText('F1 (폐모음 ↑ ↓ 개모음)', 0, 0);
    ctx.restore();

    ctx.font = '600 14px system-ui, "Noto Sans KR", sans-serif';
    for (const v of REFERENCE) {
      ctx.fillStyle = THEME.gridStrong;
      ctx.fillText(v.label, x(v.f2), y(v.f1) + 5);
    }
    this.trail.forEach((p, i) => {
      const alpha = (i + 1) / this.trail.length;
      ctx.fillStyle = `rgba(255,138,61,${alpha.toFixed(2)})`;
      ctx.beginPath();
      ctx.arc(x(p.f2), y(p.f1), i === this.trail.length - 1 ? 6 : 3, 0, Math.PI * 2);
      ctx.fill();
    });
  }

  reset(): void {
    this.trail = [];
  }
}
