import type { Features, Visualizer } from '../core/types';
import { Surface, THEME } from './canvas';

/**
 * 스크롤 스펙트로그램 (0~maxHz) + 포먼트 점 오버레이.
 * 오프스크린 캔버스에 한 열씩 그려 넣고 화면에 복사한다.
 */
export class SpectrogramView implements Visualizer {
  readonly id = 'spectrogram';
  private surface: Surface;
  private off: HTMLCanvasElement;
  private offCtx: CanvasRenderingContext2D;
  private columns = 400;
  private rows = 256;
  private col = 0;
  private pendingCols: { spec: Float32Array; binHz: number; formants: number[] }[] = [];

  constructor(
    canvas: HTMLCanvasElement,
    private readonly maxHz = 5000,
    private readonly floorDb = -100,
    private readonly ceilDb = -20,
  ) {
    this.surface = new Surface(canvas);
    this.off = document.createElement('canvas');
    this.off.width = this.columns;
    this.off.height = this.rows;
    this.offCtx = this.off.getContext('2d')!;
    this.offCtx.fillStyle = THEME.bg;
    this.offCtx.fillRect(0, 0, this.columns, this.rows);
  }

  push(f: Readonly<Features>): void {
    if (f.spectrum) {
      this.pendingCols.push({ spec: f.spectrum.magnitudesDb, binHz: f.spectrum.binHz, formants: f.formants?.frequencies ?? [] });
    }
  }

  private drawColumn(spec: Float32Array, binHz: number, formants: number[]): void {
    const img = this.offCtx.createImageData(1, this.rows);
    for (let r = 0; r < this.rows; r++) {
      const hz = ((this.rows - 1 - r) / (this.rows - 1)) * this.maxHz;
      const bin = Math.min(spec.length - 1, Math.round(hz / binHz));
      const v = Math.max(0, Math.min(1, (spec[bin] - this.floorDb) / (this.ceilDb - this.floorDb)));
      const [cr, cg, cb] = colormap(v);
      img.data.set([cr, cg, cb, 255], r * 4);
    }
    for (const fhz of formants.slice(0, 4)) {
      if (fhz > this.maxHz) continue;
      const r = Math.round((1 - fhz / this.maxHz) * (this.rows - 1));
      for (let d = -1; d <= 1; d++) if (r + d >= 0 && r + d < this.rows) img.data.set([255, 138, 61, 255], (r + d) * 4);
    }
    this.offCtx.putImageData(img, this.col, 0);
    this.col = (this.col + 1) % this.columns;
  }

  render(): void {
    for (const c of this.pendingCols) this.drawColumn(c.spec, c.binHz, c.formants);
    this.pendingCols = [];
    const s = this.surface;
    s.fit();
    s.clear();
    const { ctx, width: w, height: h } = s;
    const axisW = 44;
    const plotW = w - axisW;
    ctx.imageSmoothingEnabled = false;
    // 링버퍼 → 오래된 것부터 왼쪽에
    const leftW = this.columns - this.col;
    ctx.drawImage(this.off, this.col, 0, leftW, this.rows, axisW, 0, (leftW / this.columns) * plotW, h);
    ctx.drawImage(this.off, 0, 0, this.col, this.rows, axisW + (leftW / this.columns) * plotW, 0, (this.col / this.columns) * plotW, h);
    ctx.fillStyle = THEME.text;
    ctx.font = THEME.font;
    ctx.textAlign = 'right';
    for (let hz = 0; hz <= this.maxHz; hz += 1000) {
      const yy = h - (hz / this.maxHz) * h;
      ctx.fillText(`${hz / 1000}k`, axisW - 6, Math.max(12, Math.min(h - 2, yy + 4)));
    }
  }

  reset(): void {
    this.offCtx.fillStyle = THEME.bg;
    this.offCtx.fillRect(0, 0, this.columns, this.rows);
    this.col = 0;
  }
}

/** 어두운 남색 → 보라 → 주황 → 노랑 (magma 근사) */
function colormap(v: number): [number, number, number] {
  const stops: [number, number, number, number][] = [
    [0, 15, 17, 21],
    [0.3, 60, 30, 110],
    [0.6, 190, 55, 90],
    [0.85, 250, 150, 60],
    [1, 252, 240, 160],
  ];
  for (let i = 1; i < stops.length; i++) {
    if (v <= stops[i][0]) {
      const [p0, r0, g0, b0] = stops[i - 1];
      const [p1, r1, g1, b1] = stops[i];
      const t = (v - p0) / (p1 - p0);
      return [r0 + (r1 - r0) * t, g0 + (g1 - g0) * t, b0 + (b1 - b0) * t];
    }
  }
  return [252, 240, 160];
}
