import type { Features } from './core/types';
import { KaraokeCoach } from './karaoke/coach';
import { MediaElementClock, StopwatchClock, YouTubeClock, type PlaybackClock } from './karaoke/clock';
import { trackDuration, type MelodyTrack } from './karaoke/melody';
import { offsetForFirstNoteAt } from './karaoke/sync';
import { parseMidi } from './karaoke/midi';
import { parseYouTubeId } from './karaoke/youtube';
import { KaraokeView } from './viz/karaoke';
import ExtractWorker from './karaoke/extract.worker.ts?worker';

const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;

export interface KaraokeController {
  onFeatures(f: Readonly<Features>): void;
  render(): void;
}

/**
 * 노래방 모드 UI.
 * - 유튜브 링크 → 공식 IFrame 플레이어로 영상(가사·반주) 재생, 진행 시각을 시계로 사용
 * - 음정 막대 = MIDI 파일, 또는 사용자가 가진 오디오 파일에서 자동 추출 (해당 오디오는 반주로도 재생 가능)
 * - 마이크 음정을 코치에 넣어 "올려요/내려요/좋아요"와 점수를 실시간 표시
 */
export function setupKaraoke(startMic: () => Promise<void>): KaraokeController {
  const status = $('karaoke-status');
  const coach = new KaraokeCoach();
  let clock: PlaybackClock = new StopwatchClock();
  let ytPlayer: YT.Player | null = null;
  let backing: HTMLAudioElement | null = null;
  let active = false;
  const offset = () => Number(($('offset') as HTMLInputElement).value) || 0;
  const songTime = () => clock.now() + offset();
  const view = new KaraokeView($('cv-karaoke'), songTime);

  const setTrack = (track: MelodyTrack) => {
    coach.track = track;
    view.track = track;
    coach.reset();
    view.reset();
    status.textContent = `음정 막대 준비됨: ${track.title} · ${track.notes.length}개 음 · ${trackDuration(track).toFixed(0)}초 (${track.source === 'midi' ? 'MIDI' : '오디오 자동 추출'})`;
  };
  const applyOptions = () => {
    coach.options.transpose = Number(($('transpose') as HTMLInputElement).value) || 0;
    coach.options.octaveFree = ($('octave-free') as HTMLInputElement).checked;
    view.transpose = coach.options.transpose;
  };
  ['transpose', 'octave-free'].forEach((id) => $(id).addEventListener('change', applyOptions));

  // ---- 수동 싱크 (임베드가 막히거나 TV·PC로 영상을 틀 때) ----
  const offsetInput = $('offset') as HTMLInputElement;
  const setOffset = (v: number) => {
    offsetInput.value = (Math.round(v * 100) / 100).toFixed(2);
  };
  const alignNow = () => {
    if (!coach.track) return;
    setOffset(offsetForFirstNoteAt(coach.track, clock.now()));
    coach.reset();
    view.reset();
  };
  const nudge = (d: number) => setOffset(offset() + d);
  $('btn-align').addEventListener('click', alignNow);
  $('btn-nudge-back').addEventListener('click', () => nudge(-0.1));
  $('btn-nudge-fwd').addEventListener('click', () => nudge(0.1));
  document.addEventListener('keydown', (e) => {
    if (!active || (e.target as HTMLElement).closest('input, select, textarea')) return;
    if (e.code === 'Space') alignNow();
    else if (e.code === 'ArrowLeft') nudge(-0.1);
    else if (e.code === 'ArrowRight') nudge(0.1);
    else return;
    e.preventDefault();
  });

  $('btn-yt-tab').addEventListener('click', () => {
    const id = parseYouTubeId(($('yt-url') as HTMLInputElement).value);
    if (!id) {
      status.textContent = '유튜브 링크를 인식하지 못했습니다.';
      return;
    }
    window.open(`https://www.youtube.com/watch?v=${id}`, '_blank', 'noopener');
    ytPlayer?.destroy();
    ytPlayer = null;
    $('yt-player').replaceChildren();
    clock = new StopwatchClock();
    status.textContent = '유튜브를 새 탭에서 열었습니다. [노래 시작] 후, 첫 가사가 나오는 순간 [지금 첫 음!](스페이스)을 누르세요.';
  });

  $('btn-yt').addEventListener('click', async () => {
    const id = parseYouTubeId(($('yt-url') as HTMLInputElement).value);
    if (!id) {
      status.textContent = '유튜브 링크를 인식하지 못했습니다.';
      return;
    }
    try {
      await loadYouTubeApi();
    } catch (err) {
      status.textContent = `${(err as Error).message} — 네트워크를 확인하세요.`;
      return;
    }
    ytPlayer?.destroy();
    const host = document.createElement('div');
    $('yt-player').replaceChildren(host);
    ytPlayer = new window.YT!.Player(host, {
      videoId: id,
      playerVars: { playsinline: 1, rel: 0 },
      events: {
        onReady: () => (status.textContent = '영상 준비됨. 음정 막대를 불러온 뒤 [노래 시작]을 누르세요.'),
        onError: (e) => (status.textContent = `영상 재생 불가 (코드 ${e.data}) — 퍼가기가 금지된 영상일 수 있습니다.`),
      },
    });
    clock = new YouTubeClock(ytPlayer);
  });

  $<HTMLInputElement>('melody-midi').addEventListener('change', async (e) => {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    try {
      setTrack(parseMidi(new Uint8Array(await file.arrayBuffer()), file.name));
    } catch (err) {
      status.textContent = `MIDI 읽기 실패: ${(err as Error).message}`;
    }
  });

  $<HTMLInputElement>('melody-audio').addEventListener('change', async (e) => {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    status.textContent = `오디오 디코딩 중: ${file.name}`;
    try {
      const ctx = new AudioContext();
      const buf = await ctx.decodeAudioData(await file.arrayBuffer());
      await ctx.close();
      const mono = new Float32Array(buf.length);
      for (let c = 0; c < buf.numberOfChannels; c++) {
        const d = buf.getChannelData(c);
        for (let i = 0; i < d.length; i++) mono[i] += d[i] / buf.numberOfChannels;
      }
      const worker = new ExtractWorker();
      worker.onmessage = (m: MessageEvent) => {
        if (m.data.type === 'progress') status.textContent = `멜로디 추출 중… ${Math.round(m.data.value * 100)}%`;
        else {
          worker.terminate();
          if (m.data.type === 'done') setTrack(m.data.track);
          else status.textContent = `추출 실패: ${m.data.message}`;
        }
      };
      worker.postMessage({ samples: mono, sampleRate: buf.sampleRate, title: file.name }, [mono.buffer]);
      // 유튜브 영상이 없으면 이 파일을 반주로 재생
      if (!ytPlayer) {
        backing?.pause();
        backing = new Audio(URL.createObjectURL(file));
        clock = new MediaElementClock(backing);
      }
    } catch (err) {
      status.textContent = `오디오 읽기 실패: ${(err as Error).message}`;
    }
  });

  $('btn-sing').addEventListener('click', async () => {
    applyOptions();
    try {
      await startMic();
    } catch (err) {
      status.textContent = `마이크 시작 실패: ${(err as Error).message}`;
      return;
    }
    coach.reset();
    view.reset();
    if (ytPlayer) {
      ytPlayer.seekTo(0, true);
      ytPlayer.playVideo();
    } else if (backing) {
      backing.currentTime = 0;
      await backing.play();
    } else clock = new StopwatchClock();
    active = true;
    if (!ytPlayer && !backing && coach.track) status.textContent = '수동 싱크: 첫 가사가 나오는 순간 [지금 첫 음!](스페이스)을 누르세요.';
    if (!coach.track) status.textContent = '음정 막대 없이 시작했습니다 — 내 음정만 표시됩니다.';
  });

  return {
    onFeatures(f) {
      if (!active) return;
      const t = songTime();
      view.pushGuidance(t, coach.update(t, f.pitch));
    },
    render() {
      view.render();
    },
  };
}

let ytApi: Promise<void> | null = null;
function loadYouTubeApi(): Promise<void> {
  if (window.YT?.Player) return Promise.resolve();
  ytApi ??= new Promise((resolve, reject) => {
    window.onYouTubeIframeAPIReady = () => resolve();
    const s = document.createElement('script');
    s.src = 'https://www.youtube.com/iframe_api';
    s.onerror = () => {
      ytApi = null;
      s.remove();
      reject(new Error('YouTube API 로드 실패'));
    };
    document.head.appendChild(s);
  });
  return ytApi;
}
