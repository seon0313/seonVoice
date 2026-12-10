import type { MelodyTrack } from './melody';

/**
 * 수동 싱크: 첫 음이 시작돼야 하는 순간에 탭했을 때의 오프셋.
 * 곡 시각 = 시계 + 오프셋 이므로, 탭 시점의 곡 시각이 첫 음 시작이 되도록 한다.
 */
export function offsetForFirstNoteAt(track: MelodyTrack, clockNow: number): number {
  return (track.notes[0]?.start ?? 0) - clockNow;
}
