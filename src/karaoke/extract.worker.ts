/// <reference lib="webworker" />
import { extractMelody } from './extract';

self.onmessage = (e: MessageEvent<{ samples: Float32Array; sampleRate: number; title: string }>) => {
  const { samples, sampleRate, title } = e.data;
  try {
    const track = extractMelody(samples, sampleRate, title, { onProgress: (p) => self.postMessage({ type: 'progress', value: p }) });
    self.postMessage({ type: 'done', track });
  } catch (err) {
    self.postMessage({ type: 'error', message: (err as Error).message });
  }
};
