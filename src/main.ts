import { createDefaultPipeline } from './analyzers';
import { setupKaraoke } from './karaoke-ui';
import { AudioSource } from './audio/source';
import { midiToName } from './dsp/music';
import { synthVowel, VOWELS } from './dsp/synth';
import { PitchTrackView } from './viz/pitch-track';
import { SpectrogramView } from './viz/spectrogram';
import { TunerView } from './viz/tuner';
import { VocalTractView } from './viz/vocal-tract';
import { VowelChartView } from './viz/vowel-chart';
import type { Pipeline } from './core/pipeline';
import type { Visualizer } from './core/types';

const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;
const status = $('status');
const btnMic = $<HTMLButtonElement>('btn-mic');
const btnDemo = $<HTMLButtonElement>('btn-demo');
const btnStop = $<HTMLButtonElement>('btn-stop');
const fileInput = $<HTMLInputElement>('file');
const a4Input = $<HTMLInputElement>('a4');
const targetSel = $<HTMLSelectElement>('target');
const tractSel = $<HTMLSelectElement>('tract');

for (let m = 36; m <= 84; m++) targetSel.add(new Option(midiToName(m), String(m)));

const pitchTrack = new PitchTrackView($('cv-track'));
const visualizers: Visualizer[] = [
  new TunerView($('cv-tuner')),
  pitchTrack,
  new VocalTractView($('cv-tract')),
  new VowelChartView($('cv-vowel')),
  new SpectrogramView($('cv-spec')),
];

let pipeline: Pipeline = build();
function build(): Pipeline {
  const p = createDefaultPipeline({
    pitch: { a4: Number(a4Input.value) || 440 },
    vocalTract: { lengthCm: Number(tractSel.value) },
  });
  visualizers.forEach((v) => p.addVisualizer(v));
  return p;
}
const rebuild = () => {
  pipeline = build();
  visualizers.forEach((v) => v.reset?.());
};
a4Input.addEventListener('change', rebuild);
tractSel.addEventListener('change', rebuild);
targetSel.addEventListener('change', () => {
  pitchTrack.target = targetSel.value ? Number(targetSel.value) : null;
});

const source = new AudioSource((frame) => karaoke.onFeatures(pipeline.process(frame)));
const karaoke = setupKaraoke(async () => {
  pipeline.reset();
  await source.startMicrophone();
  setRunning(true, `노래방 · 마이크 입력 분석 중 · ${source.sampleRate} Hz`);
});

function setRunning(running: boolean, msg: string) {
  btnStop.disabled = !running;
  status.textContent = msg;
}

async function run(label: string, start: () => Promise<void>) {
  try {
    pipeline.reset();
    await start();
    setRunning(true, `${label} · ${source.sampleRate} Hz`);
  } catch (err) {
    setRunning(false, `시작 실패: ${(err as Error).message}`);
  }
}

btnMic.addEventListener('click', () => run('마이크 입력 분석 중', () => source.startMicrophone()));
fileInput.addEventListener('change', () => {
  const file = fileInput.files?.[0];
  if (file) run(`파일 분석 중: ${file.name}`, () => source.startFile(file, () => setRunning(false, '파일 재생 끝')));
  fileInput.value = '';
});
btnDemo.addEventListener('click', () => {
  // 아-이-우-에-오, 음정을 조금씩 바꾸고 비브라토를 섞은 합성 모음
  const sr = 48000;
  const parts = (['a', 'i', 'u', 'e', 'o'] as const).map((v, i) =>
    synthVowel({ f0: 196 * Math.pow(2, [0, 2, 4, 5, 7][i] / 12) * Math.pow(2, (i % 2 ? 12 : -8) / 1200), formants: VOWELS[v], vibratoHz: 5.5, vibratoCents: 30 }, sr, 1.2),
  );
  const all = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
  let o = 0;
  for (const p of parts) {
    all.set(p, o);
    o += p.length;
  }
  run('데모 재생 중 (아·이·우·에·오)', () => source.startSamples(all, sr, () => setRunning(false, '데모 끝')));
});
btnStop.addEventListener('click', async () => {
  await source.stop();
  setRunning(false, '정지됨');
});

const loop = () => {
  pipeline.render();
  karaoke.render();
  requestAnimationFrame(loop);
};
requestAnimationFrame(loop);

// 디버깅/자동 테스트용 훅
(window as unknown as { seonvoice: unknown }).seonvoice = { get pipeline() { return pipeline; }, source };
