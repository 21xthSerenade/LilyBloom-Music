import { useLayoutEffect, useRef } from 'react';
import { claimVideoSurface, type VideoFit, type VideoSurfaceMode } from '@/state/video';

/** Where the playing music video shows (state/video.ts). */
export function VideoSurface({
  fit = 'cover',
  mode = 'full',
  className,
}: {
  fit?: VideoFit;
  mode?: VideoSurfaceMode;
  className?: string;
}) {
  const host = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => claimVideoSurface(host.current!, fit, mode), [fit, mode]);
  return <div ref={host} className={className} aria-hidden="true" />;
}
