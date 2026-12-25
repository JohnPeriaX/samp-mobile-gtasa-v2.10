/* Mini music player state. Tracks are data: URLs (picked through the native
   file picker) so playback stays inside the strict CSP. The playlist and
   volume persist through the native store bridge. */

import {blobGetJson, blobSetJson} from "./store";

export type Track = {
  id: string;
  name: string;
  src: string;
};

export type MusicState = {
  tracks: Track[];
  index: number;
  volume: number;
  loop: boolean;
};

export const MUSIC_KEY = "xn.music.v1";

export const DEFAULT_MUSIC: MusicState = {tracks: [], index: 0, volume: 0.7, loop: false};

export function isMusicState(value: unknown): value is MusicState {
  if (!value || typeof value !== "object") return false;
  const v = value as Partial<MusicState>;
  return Array.isArray(v.tracks) && typeof v.index === "number"
    && typeof v.volume === "number" && typeof v.loop === "boolean";
}

export async function loadMusic(): Promise<MusicState> {
  const value = await blobGetJson<unknown>(MUSIC_KEY, DEFAULT_MUSIC);
  return isMusicState(value) ? value : DEFAULT_MUSIC;
}

export async function saveMusic(state: MusicState): Promise<void> {
  await blobSetJson(MUSIC_KEY, state);
}

export function currentTrack(state: MusicState): Track | null {
  if (!state.tracks.length) return null;
  const index = ((state.index % state.tracks.length) + state.tracks.length) % state.tracks.length;
  return state.tracks[index] ?? null;
}

export function nextIndex(state: MusicState, step: number): number {
  if (!state.tracks.length) return 0;
  const count = state.tracks.length;
  return ((state.index + step) % count + count) % count;
}

export function trackId(name: string, size: number): string {
  let hash = 0;
  for (let i = 0; i < name.length; i++) hash = (hash * 31 + name.charCodeAt(i)) | 0;
  return "t" + Math.abs(hash) + "-" + size;
}
