import type { AppleArtistArt } from '@/data/apple/artistArt';
import { usePreparedSignatureSrc, type ArtistSignature } from '@/data/artistSignature';

function SignedByCaption({ name, className = '' }: { name: string; className?: string }) {
  return (
    <p className={`type-callout text-secondary ${className}`.trim()}>
      Signed by <span className="font-semibold text-primary">{name}</span>
    </p>
  );
}

/** The name, Apple's title logo, or (when configured and no Apple logo exists) the. */
export function ArtistName({
  name,
  apple,
  signature,
  darkSurface,
}: {
  name: string;
  apple: AppleArtistArt | null;
  signature: ArtistSignature | null;
  darkSurface: boolean;
}) {
  const logo = apple?.logoUrl ?? null;
  const activeSignature = logo === null ? signature : null;
  const prepared = usePreparedSignatureSrc(activeSignature, darkSurface);
  const imageSrc = logo ?? (activeSignature ? prepared.src : null);
  const isSignature = logo === null && activeSignature !== null;
  const aspect = isSignature
    ? Math.min(Math.max(activeSignature.aspect, 0.4), 6)
    : (apple?.logoAspect ?? 1);
  const [shown, setShown] = useState<string | null>(null);
  const imageShown = Boolean(imageSrc && shown === imageSrc);
  const svgFilter =
    isSignature && prepared.isSvg ? (darkSurface ? 'brightness(0) invert(1)' : 'brightness(0)') : undefined;

  return (
    <div className="flex w-full flex-col items-center">
      <h1
        className="type-header-emphasized text-[clamp(34px,5vw,64px)] leading-[1.05] text-primary [[data-tint=dark]_&]:[text-shadow:0_2px_20px_#00000059] [[data-theme=dark]_&]:[text-shadow:0_2px_20px_#00000059] [[data-tint=light]_&]:[text-shadow:none] data-logo:w-full data-logo:[text-shadow:none]"
        data-logo={imageShown || undefined}
      >
        {!imageShown && name}
        {imageSrc && (
          <img
            key={imageSrc}
            className={
              isSignature
                ? prepared.isSvg
                  ? 'mx-auto mt-0 mb-1 block h-[clamp(56px,11vh,112px)] w-auto max-w-[min(57%,448px)] object-contain'
                  : 'mx-auto mt-0 mb-1 block h-auto max-h-[min(calc((100vw-var(--web-navigation-width))/1.93*0.21),14.7vh)] w-auto max-w-[min(57%,448px)] object-contain [filter:drop-shadow(0_2px_12px_#00000033)]'
                : 'mx-auto mt-0 mb-1.5 block h-auto max-h-[min(calc((100vw-var(--web-navigation-width))/1.93*0.3),21vh)] w-auto max-w-[min(82%,640px)] [filter:drop-shadow(0_2px_16px_#00000040)]'
            }
            src={imageSrc}
            alt={imageShown ? name : ''}
            hidden={!imageShown}
            referrerPolicy="no-referrer"
            style={{
              aspectRatio: String(aspect),
              ...(svgFilter ? { filter: svgFilter } : {}),
            }}
            decoding="async"
            onLoad={() => setShown(imageSrc)}
          />
        )}
      </h1>
      {isSignature && imageShown && <SignedByCaption name={name} className="mt-0.5 text-center" />}
    </div>
  );
}

/** Handwritten signature shown at the end of the About section when Apple's logo owns the. */
export function AboutSignature({
  signature,
  name,
  darkSurface,
}: {
  signature: ArtistSignature;
  name: string;
  darkSurface: boolean;
}) {
  const prepared = usePreparedSignatureSrc(signature, darkSurface);
  const [loaded, setLoaded] = useState<string | null>(null);
  const isLoaded = Boolean(prepared.src && loaded === prepared.src);
  const aspect = Math.min(Math.max(signature.aspect, 0.4), 6);
  const svgFilter = prepared.isSvg ? (darkSurface ? 'brightness(0) invert(1)' : 'brightness(0)') : undefined;

  if (!prepared.src) return null;
  return (
    <div className="flex flex-col items-start gap-2 md:flex-1 md:items-center md:justify-center md:pl-6">
      <img
        key={prepared.src}
        src={prepared.src}
        alt={isLoaded ? name : ''}
        hidden={!isLoaded}
        decoding="async"
        className="h-24 w-auto max-w-[min(280px,100%)] object-contain md:h-auto md:max-h-[185px] md:w-full"
        style={{
          aspectRatio: String(aspect),
          maxWidth: prepared.isSvg ? 'min(100%, 420px)' : 'min(100%, 340px)',
          ...(svgFilter ? { filter: svgFilter } : {}),
        }}
        onLoad={() => setLoaded(prepared.src)}
      />
      {isLoaded && <SignedByCaption name={name} className="md:text-center" />}
    </div>
  );
}

/** An artist (report §4): full-bleed hero with the name and Play, Top Songs, then shelves. */
