import type { Frame } from './types';

/**
 * 임의 길이의 오디오 청크(예: AudioWorklet의 128샘플)를 모아
 * frameSize 길이, hopSize 간격의 겹치는 Frame으로 잘라준다.
 */
export class Framer {
  private buffer: Float32Array;
  private filled = 0;
  private totalSamples = 0;
  private frameIndex = 0;

  constructor(
    readonly sampleRate: number,
    readonly frameSize: number,
    readonly hopSize: number,
    private readonly onFrame: (frame: Frame) => void,
  ) {
    if (hopSize <= 0 || hopSize > frameSize) throw new Error('0 < hopSize <= frameSize');
    this.buffer = new Float32Array(frameSize);
  }

  push(chunk: Float32Array): void {
    let offset = 0;
    while (offset < chunk.length) {
      const n = Math.min(this.frameSize - this.filled, chunk.length - offset);
      this.buffer.set(chunk.subarray(offset, offset + n), this.filled);
      this.filled += n;
      offset += n;
      this.totalSamples += n;
      if (this.filled === this.frameSize) {
        this.onFrame({
          samples: this.buffer.slice(),
          sampleRate: this.sampleRate,
          time: this.totalSamples / this.sampleRate,
          index: this.frameIndex++,
        });
        // hop만큼 밀어내고 나머지는 다음 프레임과 겹치게 유지
        this.buffer.copyWithin(0, this.hopSize);
        this.filled -= this.hopSize;
      }
    }
  }

  reset(): void {
    this.filled = 0;
    this.totalSamples = 0;
    this.frameIndex = 0;
  }
}
