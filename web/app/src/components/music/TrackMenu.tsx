import { ChevronRight, MoreHorizontal } from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  AddToPlaylistIcon,
  AlbumIcon,
  ArtistIcon,
  AutomixIcon,
  CopyLogIcon,
  DownloadIcon,
  HistoryIcon,
  InfoIcon,
  PlayLastIcon,
  PlayNextIcon,
  RadioIcon,
  RemoveFromPlaylistIcon,
  SleepTimerIcon,
} from '@/components/icons/MenuIcons';
import { Menu, MenuItem, MenuSeparator, type MenuPlacement } from '@/components/Menu';
import { useRemoveFromHistory, useRemoveFromPlaylist, useSignedIn } from '@/data/music/queries';
import type { Track } from '@/data/music/types';
import { downloadTrack, useDownloads } from '@/playback/download';
import type { QueueSource } from '@/playback/queue/timeline';
import { useSleepTimer } from '@/playback/sleepTimer';
import { albumPageFor, artistPageFor } from '@/shell/nowPlayingLinks';
import { openSongInfo } from '@/shell/SongInfoDialog';
import { usePlayer } from '@/state/player';
import { toast } from '@/state/toast';
import { useUi } from '@/state/ui';
import { NowPlayingItems, QuickActionsGroup, copyLog, isAddonKey } from './trackMenu/nowPlaying';
import { PlaylistChoices, SleepTimerChoices } from './trackMenu/choices';
export type TrackMenuVariant = 'outside' | 'now-playing';

function TrackMenuItems({
  track,
  variant,
  source,
  onClose,
}: {
  track: Track;
  variant: TrackMenuVariant;
  source?: QueueSource | null;
  onClose: () => void;
}) {
  const [view, setView] = useState<'main' | 'playlists' | 'sleep-timer'>('main');
  const signedIn = useSignedIn();
  const automix = usePlayer((s) => s.automix);
  const sleepEndsAt = useSleepTimer((s) => s.endsAt);
  const sleepAfterTrack = useSleepTimer((s) => s.afterTrack);
  const downloading = useDownloads((s) => s.active[track.videoId]);
  const navigate = useNavigate();
  const removeFromPlaylist = useRemoveFromPlaylist();
  const removeFromHistory = useRemoveFromHistory();

  if (view === 'playlists') {
    return <PlaylistChoices videoId={track.videoId} onDone={onClose} onBack={() => setView('main')} />;
  }
  if (view === 'sleep-timer') {
    return <SleepTimerChoices onBack={() => setView('main')} onDone={onClose} />;
  }

  const { playNext, addToQueue, startRadio } = usePlayer.getState();
  const nowPlaying = variant === 'now-playing';
  const isAddonTrack = isAddonKey(track.videoId);
  const removal = !nowPlaying && signedIn && !isAddonTrack ? (track.removal ?? null) : null;
  const historyToken =
    !nowPlaying && signedIn && !isAddonTrack && (track.historyToken ?? null) && (!source || source.type === 'library')
      ? track.historyToken!
      : null;
  const showPlaylistGroup = (signedIn && !isAddonTrack) || !!removal;
  const artistNames = track.artists.map((a) => a.name).filter(Boolean).join(', ');
  const showAlbum = !isAddonTrack && Boolean(track.album?.id || track.album?.name || nowPlaying);
  const showArtist = !isAddonTrack && track.artists.length > 0;
  const fallbackQuery = [track.title, artistNames].filter(Boolean).join(' ');

  /** Opens a page whose address may need a lookup first. */
  const go = (resolve: () => Promise<string>) => {
    onClose();
    resolve()
      .then((href) => {
        useUi.getState().setFullScreen(false);
        navigate(href);
      })
      .catch(() => toast('Couldn’t open that page'));
  };

  return (
    <>
      <QuickActionsGroup track={track} signedIn={signedIn} nowPlaying={nowPlaying} />

      {nowPlaying && <NowPlayingItems track={track} onClose={onClose} />}

      {showPlaylistGroup && (
        <>
          <MenuSeparator />
          {signedIn && !isAddonTrack && (
            <MenuItem
              icon={<AddToPlaylistIcon size={17} />}
              trailing={<ChevronRight size={14} />}
              onSelect={() => setView('playlists')}
            >
              Add to playlist
            </MenuItem>
          )}
          {removal && (
            <MenuItem
              icon={<RemoveFromPlaylistIcon size={17} />}
              onSelect={() => {
                onClose();
                removeFromPlaylist.mutate(
                  { playlistId: removal.playlistId, videoId: track.videoId, setVideoId: removal.setVideoId },
                  {
                    onSuccess: () => toast('Removed from playlist'),
                    onError: () => toast('Couldn’t remove it from the playlist'),
                  },
                );
              }}
            >
              Remove from this playlist
            </MenuItem>
          )}
        </>
      )}

      <MenuSeparator />
      {!isAddonTrack && (
        <MenuItem
          icon={<RadioIcon size={17} />}
          onSelect={() => {
            onClose();
            startRadio(track).catch(() => toast('Couldn’t start a radio for this song'));
          }}
        >
          Start radio
        </MenuItem>
      )}
      <MenuItem icon={<PlayNextIcon size={17} />} onSelect={() => (onClose(), playNext([track]), toast('Playing next'))}>
        Play next
      </MenuItem>
      <MenuItem icon={<PlayLastIcon size={17} />} onSelect={() => (onClose(), addToQueue([track]), toast('Added to queue'))}>
        Add to queue
      </MenuItem>
      <MenuItem
        icon={<DownloadIcon size={17} />}
        disabled={downloading !== undefined}
        description={downloading !== undefined ? `Downloading… ${Math.round(downloading * 100)}%` : null}
        onSelect={() => (onClose(), void downloadTrack(track))}
      >
        Download
      </MenuItem>
      {historyToken && (
        <MenuItem
          icon={<HistoryIcon size={17} />}
          onSelect={() => {
            onClose();
            removeFromHistory.mutate({ token: historyToken }, {
              onSuccess: () => toast('Removed from history'),
              onError: () => toast('Couldn’t remove it from history'),
            });
          }}
        >
          Remove from history
        </MenuItem>
      )}

      <MenuSeparator />
      {showAlbum && (
        <MenuItem
          icon={<AlbumIcon size={17} />}
          description={track.album?.name ?? null}
          onSelect={() => go(() => albumPageFor(track.videoId, track.album, fallbackQuery))}
        >
          Open album
        </MenuItem>
      )}
      {showArtist && (
        <MenuItem
          icon={<ArtistIcon size={17} />}
          description={artistNames || null}
          onSelect={() => go(() => artistPageFor(track.videoId, track.artists[0]!))}
        >
          Open artist
        </MenuItem>
      )}
      <MenuItem icon={<InfoIcon size={17} />} onSelect={() => (onClose(), openSongInfo(track))}>
        Song Info
      </MenuItem>

      {nowPlaying && (
        <>
          <MenuSeparator />
          <MenuItem
            icon={<SleepTimerIcon size={17} />}
            description={sleepEndsAt !== null ? 'On' : sleepAfterTrack ? 'After this song' : null}
            trailing={<ChevronRight size={14} />}
            onSelect={() => setView('sleep-timer')}
          >
            Sleep timer
          </MenuItem>
          {automix && (
            <MenuItem icon={<AutomixIcon size={17} />} onSelect={() => (onClose(), useUi.getState().setAudioPipelineOpen(true))}>
              Automix overview
            </MenuItem>
          )}
          <MenuItem icon={<CopyLogIcon size={17} />} onSelect={() => (onClose(), copyLog(track))}>
            Copy log
          </MenuItem>
        </>
      )}
    </>
  );
}

/** The ⋯ button for a track: `'now-playing'` (miniplayer & full-screen player) or. */
export function TrackMenu({
  track,
  className,
  placement,
  variant = 'outside',
  source,
  onOpenChange,
}: {
  track: Track;
  className?: string;
  /** Where the menu opens from the button; the player's sit at the bottom of the window. */
  placement?: MenuPlacement;
  /** Now Playing (PlayerBar + FullScreenPlayer) vs Outside Playing Now (rows/cards/search). */
  variant?: TrackMenuVariant;
  /** Optional container context for playlist/history-specific actions. */
  source?: QueueSource | null;
  /** Told when the menu opens and closes; most mounts don't need to know. */
  onOpenChange?: (open: boolean) => void;
}) {
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const close = useCallback(() => setAnchor(null), []);
  useEffect(() => {
    onOpenChange?.(anchor !== null);
  }, [anchor, onOpenChange]);

  return (
    <>
      <button
        className={className}
        aria-label={`More options for ${track.title}`}
        aria-haspopup="menu"
        aria-expanded={anchor !== null}
        data-open={anchor !== null || undefined}
        onClick={(event) => {
          event.stopPropagation();
          setAnchor(anchor ? null : event.currentTarget);
        }}
        onDoubleClick={(event) => event.stopPropagation()}
      >
        <MoreHorizontal size={18} strokeWidth={2} />
      </button>
      {anchor && (
        <Menu
          anchor={anchor}
          placement={placement}
          onClose={close}
          label={track.title}
          panelClassName="w-[252px]"
        >
          <TrackMenuItems track={track} variant={variant} source={source} onClose={close} />
        </Menu>
      )}
    </>
  );
}
