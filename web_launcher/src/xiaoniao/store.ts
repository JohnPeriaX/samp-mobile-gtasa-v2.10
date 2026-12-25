/* Small persistent key-value store for the XiaoNiao shell.
   The Android WebView runs with DOM storage disabled, so persistence goes
   through the native bridge (store.get / store.set / store.remove).
   When the bridge is unavailable (browser preview, tests) it degrades to
   an in-memory map so the UI still works for the session. */

import {request} from "../bridge";

const memory = new Map<string, string>();

function bridgeAvailable(): boolean {
  return typeof window !== "undefined" && !!window.NativeLauncher;
}

export async function storeGet(key: string): Promise<string | null> {
  if (!bridgeAvailable()) return memory.get(key) ?? null;
  try {
    const value = await request<{value: string | null}>("store.get", {key});
    return typeof value?.value === "string" ? value.value : null;
  } catch {
    return memory.get(key) ?? null;
  }
}

export async function storeSet(key: string, value: string): Promise<void> {
  memory.set(key, value);
  if (!bridgeAvailable()) return;
  try {
    await request("store.set", {key, value});
  } catch {
    /* Keep the in-memory copy; the session still behaves correctly. */
  }
}

export async function storeRemove(key: string): Promise<void> {
  memory.delete(key);
  if (!bridgeAvailable()) return;
  try {
    await request("store.remove", {key});
  } catch {
    /* ignore */
  }
}

export async function storeGetJson<T>(key: string, fallback: T): Promise<T> {
  const raw = await storeGet(key);
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export async function storeSetJson(key: string, value: unknown): Promise<void> {
  await storeSet(key, JSON.stringify(value));
}

/* Blob store: same contract, but for payloads far larger than a SharedPreferences
   value (wallpaper data URLs, music tracks). Backed by files under shell_blobs/. */

export async function blobGet(key: string): Promise<string | null> {
  if (!bridgeAvailable()) return memory.get("blob:" + key) ?? null;
  try {
    const value = await request<{value: string | null}>("blob.get", {key});
    return typeof value?.value === "string" ? value.value : null;
  } catch {
    return memory.get("blob:" + key) ?? null;
  }
}

export async function blobSet(key: string, value: string): Promise<void> {
  memory.set("blob:" + key, value);
  if (!bridgeAvailable()) return;
  try {
    await request("blob.set", {key, value});
  } catch {
    /* Keep the in-memory copy; the session still behaves correctly. */
  }
}

export async function blobRemove(key: string): Promise<void> {
  memory.delete("blob:" + key);
  if (!bridgeAvailable()) return;
  try {
    await request("blob.remove", {key});
  } catch {
    /* ignore */
  }
}

export async function blobGetJson<T>(key: string, fallback: T): Promise<T> {
  const raw = await blobGet(key);
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export async function blobSetJson(key: string, value: unknown): Promise<void> {
  await blobSet(key, JSON.stringify(value));
}
