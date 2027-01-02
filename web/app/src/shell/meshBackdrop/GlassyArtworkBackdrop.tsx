import { useEffect, useState } from 'react';
import { artworkAtPixels } from '@/lib/artwork';
export function GlassyArtworkBackdrop({ artworkUrl }: { artworkUrl: string | null }) {
  const src = artworkUrl ? artworkAtPixels(artworkUrl, 226) : null;
  const [layer, setLayer] = useState<{ current: string | null; prev: string | null; ready: boolean }>(() => ({
    current: src,
    prev: null,
    ready: false,
  }));

  useEffect(() => {
    setLayer((state) => {
      if (state.current === src) return state;
      return {
        current: src,
        prev: state.ready ? state.current : state.prev,
        ready: false,
      };
    });
  }, [src]);

  useEffect(() => {
    if (!layer.ready || !layer.prev) return;
    const id = setTimeout(() => {
      setLayer((state) => (state.ready ? { ...state, prev: null } : state));
    }, 340);
    return () => clearTimeout(id);
  }, [layer.ready, layer.prev]);

  const blurClass =
    'pointer-events-none absolute -inset-24 size-[calc(100%+12rem)] max-w-none object-cover [filter:blur(52px)_saturate(1.22)]';

  return (
    <>
      {layer.prev && <img src={layer.prev} alt="" decoding="async" className={blurClass} />}
      {layer.current && (
        <img
          key={layer.current}
          ref={(el) => {
            if (el?.complete && el.naturalWidth > 0 && !layer.ready && layer.current === src) {
              setLayer((state) => (state.current === src && !state.ready ? { ...state, ready: true } : state));
            }
          }}
          src={layer.current}
          alt=""
          decoding="async"
          onLoad={() => setLayer((state) => (state.current === src ? { ...state, ready: true } : state))}
          onTransitionEnd={() => setLayer((state) => (state.ready ? { ...state, prev: null } : state))}
          className={`${blurClass} transition-opacity duration-300 ease-out ${
            layer.ready ? 'opacity-100' : 'opacity-0'
          }`}
        />
      )}
      <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(180deg,rgba(0,0,0,0.34)_0%,rgba(0,0,0,0.48)_55%,rgba(0,0,0,0.64)_100%)]" />
      <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(115%_55%_at_50%_0%,rgba(255,255,255,0.08)_0%,transparent_60%)]" />
    </>
  );
}
