import { useQuery } from '@tanstack/react-query';
import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import { lyricsGet } from '@/lyrics/http';
import { normalized } from './apple/artistPage';

export { usePreparedSignatureSrc } from './artistSignatureInk';

export const MAX_SIGNATURE_API_URL_LENGTH = 500;

export interface ArtistSignature {
  imageUrl: string;
  aspect: number;
  format: string;
}

export function normalizeSignatureApiUrl(raw: string): string {
  return raw.trim().replace(/\/+$/, '').slice(0, MAX_SIGNATURE_API_URL_LENGTH);
}

export function isValidSignatureApiUrl(baseUrl: string): boolean {
  const base = normalizeSignatureApiUrl(baseUrl);
  return base.startsWith('http:
}

export function effectiveSignatureBaseUrl(enabled: boolean, baseUrl: string): string | null {
  if (!enabled) return null;
  const base = normalizeSignatureApiUrl(baseUrl);
  return isValidSignatureApiUrl(base) ? base : null;
}

export const useArtistSignatureSettings = create<{
  enabled: boolean;
  apiUrl: string;
  setEnabled: (on: boolean) => void;
  setApiUrl: (url: string) => void;
  hydrate: (patch: { enabled?: boolean; apiUrl?: string }) => void;
}>()(
  persist(
    (set) => ({
      enabled: false,
      apiUrl: '',
      setEnabled: (enabled) => set({ enabled }),
      setApiUrl: (raw) => set({ apiUrl: normalizeSignatureApiUrl(raw) }),
      hydrate: (patch) =>
        set((s) => ({
          enabled: typeof patch.enabled === 'boolean' ? patch.enabled : s.enabled,
          apiUrl: typeof patch.apiUrl === 'string' ? normalizeSignatureApiUrl(patch.apiUrl) : s.apiUrl,
        })),
    }),
    { name: 'lilybloom:signature', version: 1 },
  ),
);

interface RawSignature {
  asset?: string | { url?: string; format?: string; width?: number; height?: number };
  url?: string;
  original_url?: string;
  originalUrl?: string;
  format?: string;
  width?: number;
  height?: number;
  verification?: string;
  license?: { status?: string };
}

function extractUrl(sig: RawSignature): string | null {
  const candidates = [
    typeof sig.asset === 'object' && sig.asset !== null ? sig.asset.url : undefined,
    typeof sig.asset === 'string' ? sig.asset : undefined,
    sig.url,
    sig.original_url,
    sig.originalUrl,
  ];
  for (const candidate of candidates) {
    if (typeof candidate === 'string' && candidate.startsWith('http')) return candidate;
  }
  return null;
}

function extractFormat(sig: RawSignature, url: string): string {
  const assetFormat = typeof sig.asset === 'object' && sig.asset !== null ? sig.asset.format : undefined;
  const raw = (assetFormat ?? sig.format ?? '').trim().toLowerCase();
  if (raw) return raw;
  const cleanUrl = url.split('?')[0] ?? url;
  const lastDot = cleanUrl.lastIndexOf('.');
  return lastDot >= 0 ? cleanUrl.slice(lastDot + 1).toLowerCase() : '';
}

function extractDimensions(sig: RawSignature): { width: number | null; height: number | null } {
  const asset = typeof sig.asset === 'object' && sig.asset !== null ? sig.asset : null;
  const rawW = typeof sig.width === 'number' && sig.width > 0 ? sig.width : asset?.width;
  const rawH = typeof sig.height === 'number' && sig.height > 0 ? sig.height : asset?.height;
  return {
    width: typeof rawW === 'number' && rawW > 0 ? rawW : null,
    height: typeof rawH === 'number' && rawH > 0 ? rawH : null,
  };
}

function extractAspect(sig: RawSignature): number {
  const { width, height } = extractDimensions(sig);
  return width !== null && height !== null ? width / height : 2.5;
}

function extractArea(sig: RawSignature): number {
  const { width, height } = extractDimensions(sig);
  return width !== null && height !== null ? width * height : 0;
}

function rankSignature(sig: RawSignature, url: string): number {
  const status = (sig.license?.status ?? '').toLowerCase();
  const license = status === 'known' ? 2 : status === 'requires_review' ? 1 : 0;
  const format = extractFormat(sig, url);
  const formatScore = format === 'svg' ? 2 : format === 'png' ? 1 : 0;
  const verification = (sig.verification ?? '').toLowerCase();
  const verificationScore =
    verification === 'artist_verified' ? 3 : verification === 'verified' ? 2 : verification === 'unverified' ? 1 : 0;
  const panoramic = extractAspect(sig) >= 1.4 ? 1 : 0;
  return license * 1000 + formatScore * 100 + verificationScore * 10 + panoramic;
}

/** Mirrors Android's ArtistSignatureRepository.parse(): ranks by license, SVG preference. */
export function parseArtistSignature(body: string): ArtistSignature | null {
  let root: { signatures?: unknown; matches?: unknown };
  try {
    root = JSON.parse(body) as { signatures?: unknown; matches?: unknown };
  } catch {
    return null;
  }
  if (!Array.isArray(root?.signatures)) {
    if (Array.isArray(root?.matches)) return null;
    return null;
  }

  let best: ArtistSignature | null = null;
  let bestScore = -Infinity;
  let bestArea = -1;

  for (const item of root.signatures) {
    if (!item || typeof item !== 'object') continue;
    const sig = item as RawSignature;
    const url = extractUrl(sig);
    if (!url) continue;
    const score = rankSignature(sig, url);
    const area = extractArea(sig);
    if (best === null || score > bestScore || (score === bestScore && area > bestArea)) {
      bestScore = score;
      bestArea = area;
      best = {
        imageUrl: url,
        aspect: extractAspect(sig),
        format: extractFormat(sig, url),
      };
    }
  }
  return best;
}

/** `true` when `GET base/v1/health` responds 2xx. */
export async function checkSignatureHealth(rawUrl: string): Promise<boolean> {
  const base = normalizeSignatureApiUrl(rawUrl);
  if (!isValidSignatureApiUrl(base)) return false;
  const body = await lyricsGet(`${base}/v1/health`, { patient: true });
  return body !== null;
}

export async function fetchArtistSignature(artistName: string, baseUrl: string): Promise<ArtistSignature | null> {
  const base = normalizeSignatureApiUrl(baseUrl);
  if (!isValidSignatureApiUrl(base) || !artistName.trim()) return null;
  const body = await lyricsGet(`${base}/v1/signatures?artist=${encodeURIComponent(artistName.trim())}`, {
    patient: true,
  });
  return body ? parseArtistSignature(body) : null;
}

/** Looks up the artist's handwritten signature when enabled & configured. */
export function useArtistSignature(artistName: string | undefined): ArtistSignature | null {
  const enabled = useArtistSignatureSettings((s) => s.enabled);
  const apiUrl = useArtistSignatureSettings((s) => s.apiUrl);
  const baseUrl = effectiveSignatureBaseUrl(enabled, apiUrl);
  const key = artistName ? normalized(artistName) : '';

  const query = useQuery({
    queryKey: ['artist-signature', key, baseUrl],
    queryFn: () => fetchArtistSignature(artistName!, baseUrl!),
    enabled: Boolean(artistName && baseUrl && key),
    staleTime: Infinity,
    gcTime: 30 * 60_000,
    retry: (count, error) => !(error instanceof Error && error.name === 'AbortError') && count < 3,
    retryDelay: (attempt) => [2000, 5000, 10000][attempt] ?? 10000,
  });

  return query.data ?? null;
}
