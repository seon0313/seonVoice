import { decimate, hann } from '../dsp/basic';
import { fft } from '../dsp/fft';
import { sortNotes, type MelodyNote, type MelodyTrack } from './melody';

/**
 * 반주/원곡 오디오에서 주선율(멜로디) 자동 추출 → 음정 막대.
 *
 * 1) STFT 크기 스펙트럼 (~16–22kHz, 2048점, 10ms hop 근처)
 * 2) 배음 합산 salience: 후보 f0(10cent 간격, 100–1000Hz)마다 Σ αʰ⁻¹·(|X(h·f0)| − |X((h−½)·f0)|)
 * 3) Viterbi로 매끄러운 f0 궤적 선택 (음정 점프에 L1 비용 → 거리변환으로 O(후보 수))
 * 4) salience가 낮은 구간은 무성 처리 → 반음 단위로 분절해 MelodyNote 생성
 *
 * 한계: 원곡(보컬 포함)이나 멜로디 악기가 있는 반주에서 잘 동작한다. 멜로디가 없는 순수 MR에서는
 * 가장 두드러진 악기 선율을 따라가므로 부정확할 수 있다 → MIDI 가이드 사용 권장.
 */
export interface ExtractOptions {
  minHz: number;
  maxHz: number;
  harmonics: number;
  harmonicDecay: number;
  /** Viterbi 음정 점프 비용 (10cent 한 칸당) */
  jumpCost: number;
  /** 유성 판정: 프레임 salience ≥ 상위 분위수 × 이 값 */
  voicingRatio: number;
  minNoteSec: number;
  onProgress?: (fraction: number) => void;
}

export const DEFAULT_EXTRACT_OPTIONS: ExtractOptions = {
  minHz: 100,
  maxHz: 1000,
  harmonics: 8,
  harmonicDecay: 0.8,
  jumpCost: 0.02,
  voicingRatio: 0.35,
  minNoteSec: 0.12,
};

export interface PitchContour {
  hop: number; // 초
  /** 프레임별 MIDI(실수), 무성은 NaN */
  midi: Float32Array;
}

const CENTS_PER_BIN = 10;

export function extractContour(samples: Float32Array, sampleRate: number, opts: Partial<ExtractOptions> = {}): PitchContour {
  const o = { ...DEFAULT_EXTRACT_OPTIONS, ...opts };
  const factor = Math.max(1, Math.floor(sampleRate / 16000));
  const x = decimate(samples, factor);
  const sr = sampleRate / factor;
  const nfft = 2048;
  const hopN = Math.round(sr * 0.01);
  const win = hann(nfft);
  const nCand = Math.floor((1200 * Math.log2(o.maxHz / o.minHz)) / CENTS_PER_BIN) + 1;
  const candHz = Float64Array.from({ length: nCand }, (_, i) => o.minHz * Math.pow(2, (i * CENTS_PER_BIN) / 1200));
  const nFrames = Math.max(0, Math.floor((x.length - nfft) / hopN) + 1);

  const sal = new Float32Array(nFrames * nCand);
  const frameMax = new Float32Array(nFrames);
  const re = new Float64Array(nfft);
  const im = new Float64Array(nfft);
  const mag = new Float64Array(nfft / 2);
  const binHz = sr / nfft;

  for (let f = 0; f < nFrames; f++) {
    const off = f * hopN;
    for (let i = 0; i < nfft; i++) {
      re[i] = x[off + i] * win[i];
      im[i] = 0;
    }
    fft(re, im);
    for (let i = 0; i < nfft / 2; i++) mag[i] = Math.sqrt(Math.hypot(re[i], im[i])); // 압축 (저음 악기 우세 완화)
    let fm = 0;
    for (let c = 0; c < nCand; c++) {
      // 배음 위치 에너지 − 배음 사이(h−½) 에너지: 하위 옥타브(서브하모닉) 후보는 사이 위치에도
      // 실제 배음이 걸려 점수가 깎인다
      let s = 0;
      let w = 1;
      for (let h = 1; h <= o.harmonics; h++) {
        const bi = Math.round((candHz[c] * h) / binHz);
        if (bi + 1 >= mag.length) break;
        const between = Math.round((candHz[c] * (h - 0.5)) / binHz);
        s += w * (Math.max(mag[bi - 1] ?? 0, mag[bi], mag[bi + 1]) - Math.max(mag[between - 1] ?? 0, mag[between], mag[between + 1]));
        w *= o.harmonicDecay;
      }
      if (s < 0) s = 0;
      sal[f * nCand + c] = s;
      if (s > fm) fm = s;
    }
    frameMax[f] = fm;
    if (o.onProgress && f % 200 === 0) o.onProgress((0.8 * f) / nFrames);
  }

  // Viterbi (비용 최소화): cost = -log(정규화 salience) + jumpCost·|Δbin|
  const path = new Int32Array(nFrames);
  if (nFrames > 0) {
    const back = new Int32Array(nFrames * nCand);
    let prev = new Float64Array(nCand);
    let cur = new Float64Array(nCand);
    const arg = new Int32Array(nCand);
    const local = (f: number, c: number) => -Math.log(1e-6 + sal[f * nCand + c] / (frameMax[f] || 1));
    for (let c = 0; c < nCand; c++) prev[c] = local(0, c);
    for (let f = 1; f < nFrames; f++) {
      // L1 거리변환: m[c] = min_j prev[j] + λ|c-j|
      const m = cur;
      for (let c = 0; c < nCand; c++) {
        m[c] = prev[c];
        arg[c] = c;
      }
      for (let c = 1; c < nCand; c++) if (m[c - 1] + o.jumpCost < m[c]) { m[c] = m[c - 1] + o.jumpCost; arg[c] = arg[c - 1]; }
      for (let c = nCand - 2; c >= 0; c--) if (m[c + 1] + o.jumpCost < m[c]) { m[c] = m[c + 1] + o.jumpCost; arg[c] = arg[c + 1]; }
      for (let c = 0; c < nCand; c++) {
        back[f * nCand + c] = arg[c];
        m[c] += local(f, c);
      }
      [prev, cur] = [m, prev];
    }
    let best = 0;
    for (let c = 1; c < nCand; c++) if (prev[c] < prev[best]) best = c;
    for (let f = nFrames - 1; f >= 0; f--) {
      path[f] = best;
      if (f > 0) best = back[f * nCand + best];
    }
  }

  // 유성 판정: 경로 salience가 곡 전체 상위 90% 분위수의 voicingRatio 이상
  const pathSal = Float32Array.from({ length: nFrames }, (_, f) => sal[f * nCand + path[f]]);
  const sorted = Float32Array.from(pathSal).sort();
  const ref = sorted[Math.floor(sorted.length * 0.9)] ?? 0;
  const midiOf = (c: number) => 12 * Math.log2(candHz[c] / 440) + 69;
  const midi = new Float32Array(nFrames);
  for (let f = 0; f < nFrames; f++) midi[f] = pathSal[f] >= ref * o.voicingRatio && ref > 0 ? midiOf(path[f]) : NaN;
  o.onProgress?.(0.9);
  return { hop: hopN / sr, midi };
}

/** 연속 음정 궤적 → 반음 단위 음표. 비브라토·글라이드는 중앙값으로 흡수한다. */
export function segmentNotes(contour: PitchContour, minNoteSec = DEFAULT_EXTRACT_OPTIONS.minNoteSec): MelodyNote[] {
  const { midi, hop } = contour;
  const n = midi.length;
  // 1) 중앙값 필터 (±5프레임)로 비브라토 완화
  const smooth = new Float32Array(n);
  for (let i = 0; i < n; i++) {
    if (Number.isNaN(midi[i])) {
      smooth[i] = NaN;
      continue;
    }
    const w: number[] = [];
    for (let j = Math.max(0, i - 5); j <= Math.min(n - 1, i + 5); j++) if (!Number.isNaN(midi[j])) w.push(midi[j]);
    w.sort((a, b) => a - b);
    smooth[i] = w[w.length >> 1];
  }
  // 2) 히스테리시스 반올림: 현재 음에서 0.7반음 이상 벗어나야 음을 바꾼다
  const notes: MelodyNote[] = [];
  let cur: { start: number; midi: number; values: number[] } | null = null;
  const close = (endIdx: number) => {
    if (!cur) return;
    const vals = cur.values.sort((a, b) => a - b);
    const m = Math.round(vals[vals.length >> 1]);
    const start = cur.start * hop;
    const end = endIdx * hop;
    if (end - start >= minNoteSec) notes.push({ start, end, midi: m });
    cur = null;
  };
  for (let i = 0; i < n; i++) {
    const v = smooth[i];
    if (Number.isNaN(v)) {
      close(i);
      continue;
    }
    if (cur && Math.abs(v - cur.midi) < 0.7) cur.values.push(v);
    else {
      close(i);
      cur = { start: i, midi: Math.round(v), values: [v] };
    }
  }
  close(n);
  // 3) 같은 음이 짧은 틈(<60ms)으로 끊긴 경우 합치기
  const merged: MelodyNote[] = [];
  for (const note of sortNotes(notes)) {
    const prev = merged[merged.length - 1];
    if (prev && prev.midi === note.midi && note.start - prev.end < 0.06) prev.end = note.end;
    else merged.push({ ...note });
  }
  return merged;
}

export function extractMelody(samples: Float32Array, sampleRate: number, title: string, opts: Partial<ExtractOptions> = {}): MelodyTrack {
  const contour = extractContour(samples, sampleRate, opts);
  const notes = segmentNotes(contour, opts.minNoteSec);
  opts.onProgress?.(1);
  return { title, notes, source: 'audio' };
}
