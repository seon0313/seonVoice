import type { Features, Visualizer } from '../core/types';
import { Surface, THEME } from './canvas';

/**
 * 성도 단면 프로파일: 왼쪽=성문(성대), 오른쪽=입술.
 * 단면적은 구간마다 수십 배씩 차이 나므로 로그 스케일(2 decade)로 반지름에 매핑해 위아래 대칭 관 모양을 그린다.
 * (실제 정중시상면 해부도가 아니라 음향관 모델의 근사 — UI에 명시)
 */
export class VocalTractView implements Visualizer {
  readonly id = 'vocalTract';
  private surface: Surface;
  private last: Float32Array | null = null;
  private lastLength = 17;

  constructor(canvas: HTMLCanvasElement) {
    this.surface = new Surface(canvas);
  }

  render(f: Readonly<Features> | null): void {
    if (f?.vocalTract) {
      this.last = f.vocalTract.areas;
      this.lastLength = f.vocalTract.lengthCm;
    }
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const left = 50;
    const right = w - 50;
    const mid = h / 2;
    const maxR = h * 0.38;

    ctx.font = THEME.font;
    ctx.fillStyle = THEME.text;
    ctx.textAlign = 'center';
    ctx.fillText('성문 (성대)', left, h - 8);
    ctx.fillText('입술', right, h - 8);
    ctx.strokeStyle = THEME.grid;
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    ctx.moveTo(left, mid);
    ctx.lineTo(right, mid);
    ctx.stroke();
    ctx.setLineDash([]);

    const a = this.last;
    if (!a) {
      ctx.fillText('모음을 길게 발성해 보세요', w / 2, mid - 10);
      return;
    }
    const n = a.length;
    const sx = (right - left) / n;
    const radius = (v: number) => Math.max(1.5, Math.max(0.04, Math.min(1, (Math.log10(Math.max(v, 1e-4)) + 2) / 2)) * maxR);

    ctx.beginPath();
    for (let i = 0; i < n; i++) {
      const r = radius(a[i]);
      ctx.lineTo(left + i * sx, mid - r);
      ctx.lineTo(left + (i + 1) * sx, mid - r);
    }
    for (let i = n - 1; i >= 0; i--) {
      const r = radius(a[i]);
      ctx.lineTo(left + (i + 1) * sx, mid + r);
      ctx.lineTo(left + i * sx, mid + r);
    }
    ctx.closePath();
    ctx.fillStyle = 'rgba(90,169,255,0.18)';
    ctx.fill();
    ctx.strokeStyle = THEME.accent;
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.lineWidth = 1;

    // 성대 위치 표시
    ctx.fillStyle = THEME.formant;
    ctx.fillRect(left - 4, mid - radius(a[0]) - 4, 4, 2 * radius(a[0]) + 8);

    ctx.fillStyle = THEME.text;
    ctx.textAlign = 'left';
    ctx.fillText(`LPC 음향관 근사 (Wakita) · ${n}구간 · 가정 길이 ${this.lastLength}cm · 로그 단면적`, 10, 16);
  }

  reset(): void {
    this.last = null;
  }
}
