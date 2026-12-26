import { useEffect, useState } from 'react';
import { getBridge } from '@/extension/bridge';
import type { ArtistSignature } from './artistSignature';

const USER_AGENT = 'LilyBloomMusic/1.10.0 (Desktop; +https:
const PAPER_LUMINANCE = 0.92;
const SCAN_WHITE_FRACTION = 0.55;

async function fetchSignatureBlob(url: string, format: string): Promise<Blob | null> {
  const bridge = getBridge();
  if (bridge) {
    try {
      const response = await bridge.call(
        'lyrics.fetch',
        { url, headers: { 'User-Agent': USER_AGENT } },
        { timeoutMs: 15_000 },
      );
      if (response.status >= 200 && response.status < 300) {
        if (response.bodyEncoding === 'base64') {
          const bin = atob(response.body);
          const bytes = new Uint8Array(bin.length);
          for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
          return new Blob([bytes], { type: format === 'svg' ? 'image/svg+xml' : 'image/png' });
        }
        return new Blob([response.body], { type: format === 'svg' ? 'image/svg+xml' : 'text/plain' });
      }
    } catch {
    }
  }

  try {
    const response = await fetch(url, { referrerPolicy: 'no-referrer' });
    if (!response.ok) return null;
    return await response.blob();
  } catch {
    return null;
  }
}

/** Ports Android's SignatureInkTransformation. */
async function transformRasterInk(blob: Blob, darkSurface: boolean): Promise<Blob> {
  const bitmap = await createImageBitmap(blob).catch(() => null);
  if (!bitmap) return blob;

  try {
    const { width, height } = bitmap;
    if (width <= 0 || height <= 0) return blob;
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) return blob;

    ctx.drawImage(bitmap, 0, 0);
    const image = ctx.getImageData(0, 0, width, height);
    const { data } = image;
    const pixelCount = width * height;
    let paper = 0;

    for (let i = 0; i < data.length; i += 4) {
      const lum = (0.299 * data[i]! + 0.587 * data[i + 1]! + 0.114 * data[i + 2]!) / 255;
      if (lum >= PAPER_LUMINANCE) paper++;
    }
    if (paper / pixelCount < SCAN_WHITE_FRACTION) return blob;

    const rgb = darkSurface ? 255 : 20;
    for (let i = 0; i < data.length; i += 4) {
      const inAlpha = data[i + 3]! / 255;
      if (inAlpha <= 0) continue;
      const lum = (0.299 * data[i]! + 0.587 * data[i + 1]! + 0.114 * data[i + 2]!) / 255;
      const darkness = 1 - lum;
      if (darkness <= 0) {
        data[i + 3] = 0;
        continue;
      }
      data[i] = rgb;
      data[i + 1] = rgb;
      data[i + 2] = rgb;
      data[i + 3] = Math.max(0, Math.min(255, Math.round(darkness * inAlpha * 255)));
    }

    ctx.putImageData(image, 0, 0);
    return await new Promise<Blob>((resolve) => {
      canvas.toBlob((out) => resolve(out ?? blob), 'image/png');
    });
  } finally {
    bitmap.close();
  }
}

/** Fetches the signature image cleanly (handling Wikimedia User-Agent + raster paper. */
export function usePreparedSignatureSrc(
  signature: ArtistSignature | null,
  darkSurface: boolean,
): { src: string | null; isSvg: boolean } {
  const [src, setSrc] = useState<string | null>(null);
  const isSvg = signature?.format === 'svg';

  useEffect(() => {
    if (!signature) {
      setSrc(null);
      return;
    }

    let cancelled = false;
    let objectUrl: string | null = null;
    setSrc(null);

    void (async () => {
      const blob = await fetchSignatureBlob(signature.imageUrl, signature.format);
      if (cancelled) return;
      if (!blob) {
        setSrc(signature.imageUrl);
        return;
      }
      const processed = signature.format === 'svg' ? blob : await transformRasterInk(blob, darkSurface);
      if (cancelled) return;
      objectUrl = URL.createObjectURL(processed);
      setSrc(objectUrl);
    })();

    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [signature?.imageUrl, signature?.format, darkSurface]);

  return { src, isSvg };
}
