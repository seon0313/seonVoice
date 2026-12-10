/** HiDPI 캔버스 래퍼: CSS 크기에 맞춰 내부 해상도를 자동 조정한다. */
export class Surface {
  readonly ctx: CanvasRenderingContext2D;
  width = 0;
  height = 0;

  constructor(readonly canvas: HTMLCanvasElement) {
    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('2D canvas not supported');
    this.ctx = ctx;
  }

  /** 매 렌더 시작 시 호출. 크기가 바뀌었으면 true */
  fit(): boolean {
    const dpr = window.devicePixelRatio || 1;
    const w = Math.max(1, Math.round(this.canvas.clientWidth));
    const h = Math.max(1, Math.round(this.canvas.clientHeight));
    const changed = w !== this.width || h !== this.height || this.canvas.width !== Math.round(w * dpr);
    if (changed) {
      this.canvas.width = Math.round(w * dpr);
      this.canvas.height = Math.round(h * dpr);
      this.width = w;
      this.height = h;
    }
    this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    return changed;
  }

  clear(color = THEME.bg): void {
    this.ctx.fillStyle = color;
    this.ctx.fillRect(0, 0, this.width, this.height);
  }
}

export const THEME = {
  bg: '#0f1115',
  grid: '#232733',
  gridStrong: '#343a4a',
  text: '#9aa3b5',
  textStrong: '#e6e9ef',
  good: '#3ccf8e',
  warn: '#f2c14e',
  bad: '#ef5b5b',
  accent: '#5aa9ff',
  formant: '#ff8a3d',
  font: '12px system-ui, -apple-system, "Noto Sans KR", sans-serif',
};

/** 음정 오차(cent)에 따른 색 */
export function centsColor(cents: number): string {
  const c = Math.abs(cents);
  if (c <= 10) return THEME.good;
  if (c <= 25) return THEME.warn;
  return THEME.bad;
}
