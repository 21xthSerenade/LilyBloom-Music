import { useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';
import {
  DislikeFilledIcon,
  DislikeIcon,
  LikeFilledIcon,
  LikeIcon,
  MusicNoteIcon,
  ShareIcon,
  UpgradeIcon,
  VideoIcon,
} from '@/components/icons/MenuIcons';
import { MenuItem, MenuQuickAction, MenuQuickActions, MenuSeparator } from '@/components/Menu';
import { useLikeStatus, useSetDisliked, useSetLiked } from '@/data/music/queries';
import type { Track } from '@/data/music/types';
import { ensureAddonsLoaded, useAddons } from '@/addons/store';
import { useUpgrades } from '@/addons/upgrade';
import { config } from '@/config';
import { useParty } from '@/party/listenTogether';
import { useTrackLog } from '@/playback/trackLog';
import { useVersionSwitch, versionsOf } from '@/playback/versionSwitch';
import { describeStream } from '@/shell/NerdStats';
import { convertVersion, revertToOriginal, upgradeQuality, usePlayer } from '@/state/player';
import { copyText, toast } from '@/state/toast';
export const isAddonKey = (videoId: string) => videoId.startsWith('src:');

/** The link YouTube Music's own Share gives. */
const shareUrl = (videoId: string) => `https://music.youtube.com/watch?v=${videoId}`;
export function QuickActionsGroup({ track, signedIn, nowPlaying }: { track: Track; signedIn: boolean; nowPlaying: boolean }) {
  const ownSong = !isAddonKey(track.videoId);
  const status = useLikeStatus(signedIn && ownSong ? track.videoId : null);
  const setLiked = useSetLiked();
  const setDisliked = useSetDisliked();
  const liked = status.data === 'LIKE';
  const disliked = status.data === 'DISLIKE';
  const rated = signedIn && ownSong;

  return (
    <MenuQuickActions>
      {rated && (
        <MenuQuickAction
          icon={liked ? <LikeFilledIcon size={20} /> : <LikeIcon size={20} />}
          label={liked ? 'Liked' : 'Like'}
          active={liked}
          disabled={status.isPending || setLiked.isPending}
          onSelect={() =>
            setLiked.mutate(
              { videoId: track.videoId, liked: !liked },
              { onError: () => toast('Couldn’t update your likes') },
            )
          }
        />
      )}
      {rated && (
        <MenuQuickAction
          icon={disliked ? <DislikeFilledIcon size={20} /> : <DislikeIcon size={20} />}
          label={disliked ? 'Disliked' : 'Dislike'}
          active={disliked}
          disabled={status.isPending || setDisliked.isPending}
          onSelect={() => {
            setDisliked.mutate(
              { videoId: track.videoId, disliked: !disliked },
              { onError: () => toast('Couldn’t update your rating') },
            );
            if (!disliked && nowPlaying && usePlayer.getState().nowPlaying?.videoId === track.videoId) {
              usePlayer.getState().next();
            }
          }}
        />
      )}
      <MenuQuickAction
        icon={<ShareIcon size={20} />}
        label="Share"
        disabled={!ownSong}
        onSelect={() => void copyText(shareUrl(track.videoId), 'Link copied')}
      />
    </MenuQuickActions>
  );
}

/** The playing song's own rows: which copy ("Revert to Original" over an addon's. */
export function NowPlayingItems({ track, onClose }: { track: Track; onClose: () => void }) {
  const stream = usePlayer((s) => (s.nowPlaying?.videoId === track.videoId ? s.nowPlaying.stream : null));
  const current = usePlayer((s) => s.nowPlaying?.videoId === track.videoId);
  const addonsOn = useAddons((s) => s.playFromAddons && s.sources.some((source) => source.enabled));
  const upgrading = useUpgrades((s) => s.upgrading.includes(track.videoId));
  const noBetter = useUpgrades((s) => s.noBetter?.videoId === track.videoId);
  const inParty = useParty((s) => !!s.code);
  const ownSong = !isAddonKey(track.videoId);
  useEffect(() => void ensureAddonsLoaded(), []);
  const versions = useQuery({
    queryKey: ['versions', track.videoId],
    queryFn: () => versionsOf(track),
    enabled: current && ownSong && !inParty,
    staleTime: Infinity,
    retry: false,
  });
  const switching = useVersionSwitch((s) => s.switching === track.videoId);
  const missing = useVersionSwitch((s) => s.missing.includes(track.videoId));
  if (!current || !ownSong) return null;

  const isVideo = versions.data?.isVideo ?? !track.album;
  const onAddon = stream?.mode === 'addon';
  const copyRow = config.desktop && (addonsOn || onAddon);
  const versionRow = !inParty;
  if (!copyRow && !versionRow) return null;

  const upgrade = async () => {
    onClose();
    toast('Looking for a better copy…');
    const upgraded = await upgradeQuality();
    if (upgraded === true) toast('Upgraded to the addon’s copy');
    else if (upgraded === false) toast('No better copy found');
    else toast('Nothing to upgrade right now');
  };

  return (
    <>
      <MenuSeparator />
      {copyRow &&
        (onAddon ? (
          <MenuItem
            icon={<UpgradeIcon size={17} />}
            description={stream?.client ? `Playing from ${stream.client}` : null}
            onSelect={() => {
              onClose();
              toast(revertToOriginal() ? 'Back to YouTube’s original' : 'Couldn’t revert right now');
            }}
          >
            Revert to Original
          </MenuItem>
        ) : (
          <MenuItem
            icon={<UpgradeIcon size={17} />}
            description={isVideo ? 'Music videos play from YouTube' : stream ? null : 'Waiting for the stream…'}
            disabled={upgrading || noBetter || isVideo || !stream}
            onSelect={() => void upgrade()}
          >
            {upgrading ? 'Upgrading Quality…' : noBetter ? 'No Better Copy Found' : 'Upgrade Quality'}
          </MenuItem>
        ))}
      {versionRow && (
        <MenuItem
          icon={isVideo ? <MusicNoteIcon size={17} /> : <VideoIcon size={17} />}
          disabled={versions.isPending || switching || missing}
          onSelect={() => (onClose(), void convertVersion())}
        >
          {switching
            ? 'Converting…'
            : missing
              ? isVideo
                ? 'No Audio Version'
                : 'No Video Version'
              : isVideo
                ? 'Convert to Audio'
                : 'Convert to Video'}
        </MenuItem>
      )}
    </>
  );
}

/** The phone's Copy log: this track's log lines, then its stats for nerds. */
export function copyLog(track: Track) {
  const np = usePlayer.getState().nowPlaying;
  const ids = new Set([track.videoId, ...(np?.videoId === track.videoId ? (np.aliasVideoIds ?? []) : [])]);
  const lines = useTrackLog.getState().lines.filter((line) => line.about && ids.has(line.about));
  const text = [
    `${track.title} — ${track.artists.map((a) => a.name).join(', ')} (${track.videoId})`,
    ...lines.map((line) => `+${(line.t / 1000).toFixed(3)}s ${line.level.toUpperCase()[0]} ${line.message}`),
  ];
  if (np && np.videoId === track.videoId) {
    text.push('', '— Stats for nerds —');
    const stream = describeStream(np);
    if (stream) text.push(`Stream: ${stream}`);
    if (np.streamInfo) text.push(`Info: ${np.streamInfo}`);
    if (np.format) text.push(`Format: ${np.format}`);
    if (np.loudnessDb != null) text.push(`Loudness: ${np.loudnessDb.toFixed(1)} dB`);
  }
  void copyText(text.join('\n'), `Copied ${lines.length} log line${lines.length === 1 ? '' : 's'}`);
}
