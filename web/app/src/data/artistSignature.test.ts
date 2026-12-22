import { describe, expect, it } from 'vitest';
import { effectiveSignatureBaseUrl, isValidSignatureApiUrl, normalizeSignatureApiUrl, parseArtistSignature } from './artistSignature';

describe('artistSignature helpers', () => {
  it('normalizes and validates signature API URLs like Android AppSettings', () => {
    expect(normalizeSignatureApiUrl('  https:
    expect(isValidSignatureApiUrl('https:
    expect(isValidSignatureApiUrl('http:
    expect(isValidSignatureApiUrl('ftp:
    expect(effectiveSignatureBaseUrl(false, 'https:
    expect(effectiveSignatureBaseUrl(true, 'https:
  });

  it('returns null when ambiguous matches[] exist without signatures[]', () => {
    expect(parseArtistSignature(JSON.stringify({ matches: [{ name: 'A' }, { name: 'B' }] }))).toBeNull();
  });

  it('ranks license, SVG format, verification, panoramic bonus, then resolution area', () => {
    const body = JSON.stringify({
      signatures: [
        {
          url: 'https:
          format: 'png',
          width: 800,
          height: 300,
          verification: 'unverified',
          license: { status: 'known' },
        },
        {
          asset: {
            url: 'https:
            format: 'svg',
            width: 500,
            height: 200,
          },
          verification: 'artist_verified',
          license: { status: 'known' },
        },
      ],
    });
    expect(parseArtistSignature(body)).toEqual({
      imageUrl: 'https:
      aspect: 2.5,
      format: 'svg',
    });
  });

  it('supports legacy original_url and plain-string asset shapes', () => {
    expect(
      parseArtistSignature(
        JSON.stringify({
          signatures: [{ asset: 'https:
        }),
      ),
    ).toEqual({
      imageUrl: 'https:
      aspect: 2.5,
      format: 'png',
    });

    expect(
      parseArtistSignature(
        JSON.stringify({
          signatures: [{ original_url: 'https:
        }),
      ),
    ).toEqual({
      imageUrl: 'https:
      aspect: 2.5,
      format: 'svg',
    });
  });
});
