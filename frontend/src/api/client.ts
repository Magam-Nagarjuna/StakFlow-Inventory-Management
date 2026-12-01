import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import type { AuthResponse, ErrorResponse } from '../types/api';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api/v1';

let inMemoryAccessToken: string | null = null;
let singleFlightRefresh: Promise<string | null> | null = null;
let onSessionRefreshed: ((auth: AuthResponse) => void) | null = null;
let onSessionInvalidated: (() => void) | null = null;

export const rawClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
  },
});

export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
  },
});

export function setAccessToken(token: string | null): void {
  inMemoryAccessToken = token;
}

export function getAccessToken(): string | null {
  return inMemoryAccessToken;
}

export function registerAuthCallbacks(callbacks: {
  onRefreshed: (auth: AuthResponse) => void;
  onInvalidated: () => void;
}): void {
  onSessionRefreshed = callbacks.onRefreshed;
  onSessionInvalidated = callbacks.onInvalidated;
}

export function getCookie(name: string): string | null {
  if (typeof document === 'undefined') {
    return null;
  }
  const prefix = `${encodeURIComponent(name)}=`;
  const parts = document.cookie.split(';');
  for (const part of parts) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.substring(prefix.length));
    }
  }
  return null;
}

export async function ensureCsrfCookie(): Promise<string | null> {
  const existing = getCookie('XSRF-TOKEN');
  if (existing) {
    return existing;
  }
  await rawClient.get('/auth/csrf');
  return getCookie('XSRF-TOKEN');
}

export async function refreshAccessToken(): Promise<string | null> {
  if (singleFlightRefresh) {
    return singleFlightRefresh;
  }

  singleFlightRefresh = (async () => {
    try {
      const xsrfToken = await ensureCsrfCookie();
      const response = await rawClient.post<AuthResponse>(
        '/auth/refresh',
        undefined,
        xsrfToken ? { headers: { 'X-XSRF-TOKEN': xsrfToken } } : undefined,
      );
      setAccessToken(response.data.accessToken);
      onSessionRefreshed?.(response.data);
      return response.data.accessToken;
    } catch {
      setAccessToken(null);
      onSessionInvalidated?.();
      return null;
    } finally {
      singleFlightRefresh = null;
    }
  })();

  return singleFlightRefresh;
}

interface RetryableConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

apiClient.interceptors.request.use((config) => {
  if (inMemoryAccessToken) {
    config.headers.Authorization = `Bearer ${inMemoryAccessToken}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalConfig = error.config as RetryableConfig | undefined;
    const status = error.response?.status;
    const url = originalConfig?.url ?? '';

    const isAuthEntrypoint =
      url.includes('/auth/login') ||
      url.includes('/auth/refresh') ||
      url.includes('/auth/logout') ||
      url.includes('/auth/csrf');

    if (status === 401 && originalConfig && !originalConfig._retry && !isAuthEntrypoint) {
      originalConfig._retry = true;
      const newToken = await refreshAccessToken();
      if (newToken) {
        originalConfig.headers.Authorization = `Bearer ${newToken}`;
        return apiClient(originalConfig);
      }
    }

    return Promise.reject(error);
  },
);

export interface ParsedApiError {
  status: number;
  message: string;
  validationErrors: Record<string, string>;
}

export function extractApiError(error: unknown, fallbackMessage = 'Request failed'): ParsedApiError {
  if (axios.isAxiosError(error)) {
    const status = error.response?.status ?? 0;
    const data = error.response?.data as Partial<ErrorResponse> | undefined;
    const message = data?.message || error.message || fallbackMessage;
    const validationErrors = data?.validationErrors ?? {};
    return { status, message, validationErrors };
  }
  if (error instanceof Error) {
    return { status: 0, message: error.message, validationErrors: {} };
  }
  return { status: 0, message: fallbackMessage, validationErrors: {} };
}
