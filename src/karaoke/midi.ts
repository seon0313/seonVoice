import { sortNotes, type MelodyNote, type MelodyTrack } from './melody';

/**
 * 표준 MIDI 파일(SMF format 0/1) → 멜로디.
 * 템포 변화를 반영하고, 보컬 음역(C3–C6)에서 단선율에 가장 가까운 트랙을 자동 선택한다.
 */
export function parseMidi(bytes: Uint8Array, title = 'MIDI'): MelodyTrack {
  const r = new Reader(bytes);
  if (r.str(4) !== 'MThd') throw new Error('MIDI 파일이 아닙니다 (MThd 없음)');
  const hdrLen = r.u32();
  r.u16(); // format
  const nTracks = r.u16();
  const division = r.u16();
  r.pos += hdrLen - 6;
  if (division & 0x8000) throw new Error('SMPTE 시간 단위 MIDI는 지원하지 않습니다');

  const tempos: { tick: number; usPerQuarter: number }[] = [];
  const tracks: { tick: number; dur: number; midi: number; channel: number }[][] = [];

  for (let t = 0; t < nTracks && r.pos < bytes.length; t++) {
    if (r.str(4) !== 'MTrk') throw new Error('손상된 MIDI 트랙');
    const len = r.u32();
    const end = r.pos + len;
    const notes: { tick: number; dur: number; midi: number; channel: number }[] = [];
    const on = new Map<number, number>(); // (channel<<8|note) → start tick
    let tick = 0;
    let status = 0;
    while (r.pos < end) {
      tick += r.varint();
      let b = r.u8();
      if (b === 0xff) {
        const type = r.u8();
        const len = r.varint();
        if (type === 0x51 && len === 3) tempos.push({ tick, usPerQuarter: (r.u8() << 16) | (r.u8() << 8) | r.u8() });
        else r.pos += len;
        continue;
      }
      if (b === 0xf0 || b === 0xf7) {
        r.pos += r.varint();
        continue;
      }
      if (b & 0x80) status = b;
      else r.pos--; // running status
      const cmd = status & 0xf0;
      const ch = status & 0x0f;
      if (cmd === 0x80 || cmd === 0x90) {
        const note = r.u8();
        const vel = r.u8();
        const key = (ch << 8) | note;
        if (cmd === 0x90 && vel > 0) {
          if (!on.has(key)) on.set(key, tick);
        } else if (on.has(key)) {
          const st = on.get(key)!;
          notes.push({ tick: st, dur: tick - st, midi: note, channel: ch });
          on.delete(key);
        }
      } else if (cmd === 0xc0 || cmd === 0xd0) r.pos += 1;
      else r.pos += 2;
    }
    r.pos = end;
    tracks.push(notes);
  }

  tempos.sort((a, b) => a.tick - b.tick);
  const toSec = makeTickToSeconds(tempos, division);

  // 트랙(+채널)별 후보 중 "멜로디다움"이 가장 높은 것 선택
  const candidates: { notes: typeof tracks[number]; score: number }[] = [];
  for (const tr of tracks) {
    const byCh = new Map<number, typeof tr>();
    for (const n of tr) {
      if (n.channel === 9) continue; // 드럼
      if (!byCh.has(n.channel)) byCh.set(n.channel, []);
      byCh.get(n.channel)!.push(n);
    }
    for (const notes of byCh.values()) candidates.push({ notes, score: melodyScore(notes) });
  }
  candidates.sort((a, b) => b.score - a.score);
  const best = candidates[0]?.notes ?? [];
  const notes: MelodyNote[] = best.map((n) => ({ start: toSec(n.tick), end: toSec(n.tick + n.dur), midi: n.midi }));
  return { title, notes: monophonic(sortNotes(notes)), source: 'midi' };
}

function melodyScore(notes: { tick: number; dur: number; midi: number }[]): number {
  if (notes.length < 8) return -1;
  const inRange = notes.filter((n) => n.midi >= 48 && n.midi <= 84).length / notes.length;
  // 동시에 울리는 음이 적을수록(단선율) 가산점
  const sorted = [...notes].sort((a, b) => a.tick - b.tick);
  let overlaps = 0;
  for (let i = 1; i < sorted.length; i++) if (sorted[i].tick < sorted[i - 1].tick + sorted[i - 1].dur - 1) overlaps++;
  const mono = 1 - overlaps / sorted.length;
  return inRange * 2 + mono * 2 + Math.min(1, notes.length / 200);
}

/** 겹치는 음은 뒤 음을 우선하고 앞 음을 자른다 (화음 → 최고음 우선) */
function monophonic(notes: MelodyNote[]): MelodyNote[] {
  const out: MelodyNote[] = [];
  for (const n of notes) {
    const prev = out[out.length - 1];
    if (prev && n.start < prev.end) {
      if (Math.abs(n.start - prev.start) < 0.01) {
        if (n.midi > prev.midi) out[out.length - 1] = n;
        continue;
      }
      prev.end = n.start;
    }
    out.push({ ...n });
  }
  return out.filter((n) => n.end - n.start > 0.03);
}

function makeTickToSeconds(tempos: { tick: number; usPerQuarter: number }[], division: number): (tick: number) => number {
  const segs = [{ tick: 0, us: 500000, sec: 0 }];
  for (const t of tempos) {
    const last = segs[segs.length - 1];
    const sec = last.sec + ((t.tick - last.tick) * last.us) / division / 1e6;
    if (t.tick === last.tick) last.us = t.usPerQuarter;
    else segs.push({ tick: t.tick, us: t.usPerQuarter, sec });
  }
  return (tick) => {
    let s = segs[0];
    for (const seg of segs) if (seg.tick <= tick) s = seg;
    return s.sec + ((tick - s.tick) * s.us) / division / 1e6;
  };
}

class Reader {
  pos = 0;
  constructor(private readonly b: Uint8Array) {}
  u8(): number {
    if (this.pos >= this.b.length) throw new Error('MIDI 파일이 잘렸습니다');
    return this.b[this.pos++];
  }
  u16(): number {
    return (this.u8() << 8) | this.u8();
  }
  u32(): number {
    return ((this.u8() << 24) >>> 0) + (this.u8() << 16) + (this.u8() << 8) + this.u8();
  }
  str(n: number): string {
    let s = '';
    for (let i = 0; i < n; i++) s += String.fromCharCode(this.u8());
    return s;
  }
  varint(): number {
    let v = 0;
    for (let i = 0; i < 4; i++) {
      const c = this.u8();
      v = (v << 7) | (c & 0x7f);
      if (!(c & 0x80)) break;
    }
    return v;
  }
}
