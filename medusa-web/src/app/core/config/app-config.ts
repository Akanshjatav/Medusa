import { InjectionToken } from '@angular/core';

/** Settings that differ per instance. They come from /config.json, never from the build. */
export interface AppConfig {
  /** Where the backend is, without a trailing slash. Empty means the same address as this page. */
  readonly apiBaseUrl: string;
  readonly instanceName: string;
}

export const APP_CONFIG = new InjectionToken<AppConfig>('APP_CONFIG');

/** Reads /config.json. Runs before Angular starts, so it uses fetch instead of HttpClient. */
export async function loadAppConfig(): Promise<AppConfig> {
  const response = await fetch('/config.json', { cache: 'no-store' });
  if (!response.ok) {
    throw new Error(`/config.json could not be loaded (${response.status})`);
  }
  return parseAppConfig(await response.json());
}

export function parseAppConfig(value: unknown): AppConfig {
  const { apiBaseUrl, instanceName } = (value ?? {}) as Partial<Record<keyof AppConfig, unknown>>;
  if (typeof apiBaseUrl !== 'string' || !/^(https?:\/\/.+)?$/.test(apiBaseUrl)) {
    throw new Error('/config.json needs "apiBaseUrl": an http(s) address, or empty');
  }
  if (typeof instanceName !== 'string' || !instanceName.trim()) {
    throw new Error('/config.json needs "instanceName"');
  }
  return { apiBaseUrl: apiBaseUrl.replace(/\/+$/, ''), instanceName };
}
