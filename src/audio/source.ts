import workletUrl from './capture-worklet.ts?worker&url';
import { Framer } from '../core/framer';
import type { Frame } from '../core/types';

export interface AudioSourceOptions {
  /** 분석 프레임 길이 (샘플). 48kHz에서 2048 ≈ 43ms — 60Hz 저음까지 2주기 이상 확보 */
  frameSize: number;
  /** 프레임 간격 (샘플). 1024 ≈ 21ms → 초당 약 47프레임 */
  hopSize: number;
}

export const DEFAULT_SOURCE_OPTIONS: AudioSourceOptions = { frameSize: 2048, hopSize: 1024 };

/**
 * 마이크 또는 오디오 파일 → AudioWorklet → Framer → onFrame 콜백.
 * 파일 재생 시에는 스피커로도 소리를 내보낸다 (마이크는 하울링 방지를 위해 출력하지 않음).
 */
export class AudioSource {
  private ctx: AudioContext | null = null;
  private node: AudioWorkletNode | null = null;
  private stream: MediaStream | null = null;
  private fileNode: AudioBufferSourceNode | null = null;
  readonly options: AudioSourceOptions;

  constructor(
    private readonly onFrame: (frame: Frame) => void,
    options: Partial<AudioSourceOptions> = {},
  ) {
    this.options = { ...DEFAULT_SOURCE_OPTIONS, ...options };
  }

  get running(): boolean {
    return this.ctx !== null;
  }

  get sampleRate(): number | null {
    return this.ctx?.sampleRate ?? null;
  }

  async startMicrophone(): Promise<void> {
    await this.stop();
    // 발성 분석에는 브라우저의 음성 처리(에코 제거·노이즈 억제·자동 게인)가 방해가 되므로 끈다.
    this.stream = await navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false, channelCount: 1 },
    });
    const ctx = await this.createContext();
    ctx.createMediaStreamSource(this.stream).connect(this.node!);
  }

  async startFile(file: Blob, onEnded?: () => void): Promise<void> {
    await this.stop();
    const ctx = await this.createContext();
    const buffer = await ctx.decodeAudioData(await file.arrayBuffer());
    this.play(ctx, buffer, onEnded);
  }

  /** 합성 신호 등 샘플 배열 재생 (데모·테스트용) */
  async startSamples(samples: Float32Array, sampleRate: number, onEnded?: () => void): Promise<void> {
    await this.stop();
    const ctx = await this.createContext();
    const buffer = ctx.createBuffer(1, samples.length, sampleRate);
    buffer.copyToChannel(samples as Float32Array<ArrayBuffer>, 0);
    this.play(ctx, buffer, onEnded);
  }

  private play(ctx: AudioContext, buffer: AudioBuffer, onEnded?: () => void): void {
    const src = ctx.createBufferSource();
    src.buffer = buffer;
    src.connect(this.node!);
    src.connect(ctx.destination);
    src.onended = () => onEnded?.();
    src.start();
    this.fileNode = src;
  }

  async stop(): Promise<void> {
    this.fileNode?.stop();
    this.fileNode = null;
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    this.node?.disconnect();
    this.node = null;
    if (this.ctx) await this.ctx.close();
    this.ctx = null;
  }

  private async createContext(): Promise<AudioContext> {
    const ctx = new AudioContext({ latencyHint: 'interactive' });
    await ctx.audioWorklet.addModule(workletUrl);
    const node = new AudioWorkletNode(ctx, 'seonvoice-capture', { numberOfInputs: 1, numberOfOutputs: 0 });
    const framer = new Framer(ctx.sampleRate, this.options.frameSize, this.options.hopSize, this.onFrame);
    node.port.onmessage = (e: MessageEvent<Float32Array>) => framer.push(e.data);
    this.ctx = ctx;
    this.node = node;
    return ctx;
  }
}
