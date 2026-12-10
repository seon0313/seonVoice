/// <reference lib="webworker" />
// AudioWorklet: 입력의 첫 채널을 128샘플 블록 단위로 메인 스레드에 전달한다.
// (AudioWorkletProcessor 타입은 DOM lib에 없으므로 최소 선언)
declare const registerProcessor: (name: string, ctor: unknown) => void;
declare class AudioWorkletProcessor {
  readonly port: MessagePort;
}

class CaptureProcessor extends AudioWorkletProcessor {
  process(inputs: Float32Array[][]): boolean {
    const ch = inputs[0]?.[0];
    if (ch) this.port.postMessage(ch.slice(0));
    return true;
  }
}

registerProcessor('seonvoice-capture', CaptureProcessor);
