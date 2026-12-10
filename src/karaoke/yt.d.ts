// YouTube IFrame Player API 최소 타입 선언
declare namespace YT {
  interface PlayerOptions {
    videoId: string;
    width?: string | number;
    height?: string | number;
    playerVars?: Record<string, string | number>;
    events?: { onReady?: (e: { target: Player }) => void; onStateChange?: (e: { data: number }) => void; onError?: (e: { data: number }) => void };
  }
  class Player {
    constructor(el: HTMLElement | string, opts: PlayerOptions);
    getCurrentTime(): number;
    getPlayerState(): number;
    playVideo(): void;
    pauseVideo(): void;
    seekTo(sec: number, allowSeekAhead: boolean): void;
    destroy(): void;
  }
}
interface Window {
  YT?: typeof YT;
  onYouTubeIframeAPIReady?: () => void;
}
