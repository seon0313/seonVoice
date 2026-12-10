/** 노래방 가이드 멜로디 (음정 막대) */
export interface MelodyNote {
  /** 초 */
  start: number;
  end: number;
  /** MIDI 음 번호 (60 = C4) */
  midi: number;
}

export interface MelodyTrack {
  title: string;
  /** 시작 시각 순 정렬 */
  notes: MelodyNote[];
  /** 어떻게 얻었는지 (UI 표시용) */
  source: 'midi' | 'audio' | 'manual';
}

export function sortNotes(notes: MelodyNote[]): MelodyNote[] {
  return [...notes].sort((a, b) => a.start - b.start || a.midi - b.midi);
}

/** time에 울리고 있는 음 (이진 탐색). 겹치면 가장 최근에 시작한 음 */
export function noteAt(track: MelodyTrack, time: number): MelodyNote | null {
  const n = track.notes;
  let lo = 0;
  let hi = n.length - 1;
  let idx = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (n[mid].start <= time) {
      idx = mid;
      lo = mid + 1;
    } else hi = mid - 1;
  }
  for (let i = idx; i >= 0 && i > idx - 4; i--) if (n[i].end > time) return n[i];
  return null;
}

/** [from, to) 구간과 겹치는 음들 */
export function notesBetween(track: MelodyTrack, from: number, to: number): MelodyNote[] {
  return track.notes.filter((n) => n.end > from && n.start < to);
}

export function trackDuration(track: MelodyTrack): number {
  return track.notes.reduce((m, n) => Math.max(m, n.end), 0);
}
