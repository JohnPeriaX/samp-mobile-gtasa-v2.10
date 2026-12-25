/* Wallpaper state, persisted through the native store bridge.
   Image and video sources are data: URLs so the strict CSP
   (img-src 'self' data:, media-src 'self' data:) keeps holding. */

import {blobGetJson, blobRemove, blobSetJson} from "./store";

export type WallpaperKind = "none" | "image" | "video";

export type Wallpaper = {
  kind: WallpaperKind;
  /** data: URL, or a bundled relative asset path for presets. */
  src: string;
  name: string;
  /** 0..100 scrim strength over the wallpaper. */
  dim: number;
};

export const WALLPAPER_KEY = "xn.wallpaper.v1";

export const DEFAULT_WALLPAPER: Wallpaper = {kind: "none", src: "", name: "", dim: 0};

/* Vite fingerprints bundled assets, so the preset path must go through the
   bundler (a hand-written ./assets/... string 404s in production). */
const LAUNCHER_CITY_URL = (() => {
  try { return new URL("../assets/launcher-city.webp", import.meta.url).href; }
  catch { return "./assets/launcher-city.webp"; }
})();
const LEGACY_CITY_SRC = "./assets/launcher-city.webp";

export const WALLPAPER_PRESETS: Wallpaper[] = [
  {kind: "none", src: "", name: "Default gradient", dim: 0},
  {kind: "image", src: LAUNCHER_CITY_URL, name: "Launcher city", dim: 0},
];

const MAX_BYTES = 24 * 1024 * 1024;

export function isWallpaper(value: unknown): value is Wallpaper {
  if (!value || typeof value !== "object") return false;
  const v = value as Partial<Wallpaper>;
  return (v.kind === "none" || v.kind === "image" || v.kind === "video")
    && typeof v.src === "string"
    && typeof v.name === "string"
    && typeof v.dim === "number";
}

export async function loadWallpaper(): Promise<Wallpaper> {
  const value = await blobGetJson<unknown>(WALLPAPER_KEY, DEFAULT_WALLPAPER);
  if (!isWallpaper(value)) return DEFAULT_WALLPAPER;
  /* Repair the pre-hash preset path saved by older builds. */
  if (value.kind === "image" && value.src === LEGACY_CITY_SRC) {
    return {...value, src: LAUNCHER_CITY_URL};
  }
  return value;
}

export async function saveWallpaper(wallpaper: Wallpaper): Promise<void> {
  await blobSetJson(WALLPAPER_KEY, wallpaper);
}

export async function clearWallpaper(): Promise<void> {
  await blobRemove(WALLPAPER_KEY);
}

export function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    if (file.size > MAX_BYTES) {
      reject(new Error("File is larger than 24 MB"));
      return;
    }
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not read file"));
    reader.onload = () => {
      if (typeof reader.result === "string") resolve(reader.result);
      else reject(new Error("Could not read file"));
    };
    reader.readAsDataURL(file);
  });
}

export function kindForFile(file: File): WallpaperKind | null {
  const type = file.type.toLowerCase();
  if (type.startsWith("image/")) return "image";
  if (type.startsWith("video/")) return "video";
  return null;
}
