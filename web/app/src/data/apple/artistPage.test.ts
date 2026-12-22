import { describe, expect, it } from 'vitest';
import { parseArtistPage, parseCatalogArtist } from './artistPage';

/** The shape AppleArtistArt.kt reads: the header sits somewhere in the page's hydration. */
function page(header: object): string {
  const data = [{ intent: {}, data: { sections: [{ id: 'header', items: [header] }] } }];
  return `<html><script type="application/json" id="serialized-server-data">${JSON.stringify(data)}</script></html>`;
}

const hero = { url: 'https:

describe('parseArtistPage', () => {
  it('reads the full Mac/TV resolution photo, the title logo and Apple’s colours', () => {
    const art = parseArtistPage(
      page({
        artistLogo: { dictionary: { url: 'https:
        artwork: { dictionary: hero },
        keyColor: 'FA2D48',
      }),
    );
    expect(art).toEqual({
      heroUrl: 'https:
      heroAspect: 4,
      motion: null,
      logoUrl: 'https:
      logoAspect: 4,
      background: '#1a2b3c',
      accent: '#f0e0d0',
      keyColor: '#fa2d48',
    });
  });

  it('extracts wide Apple TV/Mac motion video and previewFrame colours when present', () => {
    const art = parseArtistPage(
      page({
        artistLogo: null,
        artwork: { dictionary: hero },
        videoArtwork: {
          dictionary: {
            motionArtistWide16x9: {
              video: 'https:
              previewFrame: { bgColor: '090a0b', textColor1: 'ffffff' },
            },
            motionArtistSquare1x1: {
              video: 'https:
            },
          },
        },
      }),
    );
    expect(art?.motion).toEqual({
      url: 'https:
      fallbackUrl: 'https:
    });
    expect(art?.background).toBe('#090a0b');
    expect(art?.accent).toBe('#ffffff');
  });

  it('keeps the photo for an artist with no logo and no key colour', () => {
    const art = parseArtistPage(page({ artistLogo: null, artwork: { dictionary: hero } }));
    expect(art?.logoUrl).toBeNull();
    expect(art?.keyColor).toBeNull();
    expect(art?.background).toBe('#1a2b3c');
  });

  it('falls back to the colour backdrop artwork', () => {
    const art = parseArtistPage(page({ artistLogo: null, artwork: null, colorBackdropArtwork: { dictionary: hero } }));
    expect(art?.heroUrl).toContain('4320x1080bb.jpg');
  });

  it('prefers wideVideoArtwork 16:9 loops ahead of square videoArtwork while preserving fallback', () => {
    const art = parseArtistPage(
      page({
        artistLogo: null,
        artwork: { dictionary: hero },
        videoArtwork: {
          dictionary: {
            motionArtistSquare1x1: { video: 'https:
          },
        },
        wideVideoArtwork: {
          dictionary: {
            motionArtistWide16x9: {
              video: 'https:
              previewFrame: { bgColor: '40585a', textColor1: 'd3f6ea' },
            },
          },
        },
      }),
    );
    expect(art?.motion).toEqual({
      url: 'https:
      fallbackUrl: 'https:
    });
    expect(art?.background).toBe('#40585a');
  });

  it('is nothing for a page without the header or with broken JSON', () => {
    expect(parseArtistPage('<html></html>')).toBeNull();
    expect(parseArtistPage('<script id="serialized-server-data">{nope</script>')).toBeNull();
    expect(parseArtistPage(page({ artistLogo: null, artwork: { dictionary: { ...hero, bgColor: '' } } }))).toBeNull();
  });
});

describe('parseCatalogArtist', () => {
  it('reads Apple Music Catalog editorial artwork and motion video', () => {
    const art = parseCatalogArtist({
      data: [
        {
          id: '479756766',
          attributes: {
            editorialArtwork: {
              bannerUber: { url: 'https:
            },
            editorialVideo: {
              motionArtistWide16x9: { video: 'https:
            },
          },
        },
      ],
    });
    expect(art?.heroUrl).toBe('https:
    expect(art?.motion).toEqual({ url: 'https:
    expect(art?.background).toBe('#112233');
  });
});
