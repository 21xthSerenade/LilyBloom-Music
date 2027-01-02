import { ChevronLeft, Minus, Plus } from 'lucide-react';
import { useEffect, useState } from 'react';
import { MenuHeader, MenuItem, MenuSeparator } from '@/components/Menu';
import { useAddToPlaylist, usePlaylistOptions } from '@/data/music/queries';
import {
  cancelSleepTimer,
  CUSTOM_MAX,
  CUSTOM_MIN,
  CUSTOM_STEP,
  formatCountdown,
  setCustomMinutes,
  setSleepFadeOut,
  sleepAfterThisSong,
  sleepDuration,
  SLEEP_PRESETS,
  startSleepTimer,
  useSleepTimer,
} from '@/playback/sleepTimer';
import { toast } from '@/state/toast';
export function PlaylistChoices({ videoId, onDone, onBack }: { videoId: string; onDone: () => void; onBack: () => void }) {
  const options = usePlaylistOptions(videoId, true);
  const add = useAddToPlaylist();
  return (
    <>
      <MenuItem icon={<ChevronLeft size={14} />} onSelect={onBack}>
        Back
      </MenuItem>
      <MenuSeparator />
      <MenuHeader>Add to Playlist</MenuHeader>
      {options.isPending && (
        <MenuItem disabled onSelect={() => {}}>
          Loading…
        </MenuItem>
      )}
      {options.isError && (
        <MenuItem disabled onSelect={() => {}}>
          Couldn’t load your playlists
        </MenuItem>
      )}
      {options.data?.length === 0 && (
        <MenuItem disabled onSelect={() => {}}>
          No playlists yet
        </MenuItem>
      )}
      {options.data?.map((option) => (
        <MenuItem
          key={option.playlistId}
          onSelect={() => {
            add.mutate(
              { playlistId: option.playlistId, videoId },
              {
                onSuccess: () => toast(`Added to ${option.title}`),
                onError: () => toast(`Couldn’t add to ${option.title}`),
              },
            );
            onDone();
          }}
        >
          {option.title}
        </MenuItem>
      ))}
    </>
  );
}

/** "12:04 left", ticking while the submenu is open. */
function useSleepRemaining(): number | null {
  const endsAt = useSleepTimer((s) => s.endsAt);
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (endsAt === null) return;
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, [endsAt]);
  return endsAt === null ? null : endsAt - now;
}

/** Android's SleepTimerPicker: presets, After this song, Custom, Fade out. */
export function SleepTimerChoices({ onBack, onDone }: { onBack: () => void; onDone: () => void }) {
  const afterTrack = useSleepTimer((s) => s.afterTrack);
  const fadeOut = useSleepTimer((s) => s.fadeOut);
  const customMinutes = useSleepTimer((s) => s.customMinutes);
  const remaining = useSleepRemaining();
  const running = remaining !== null || afterTrack;
  const choose = (minutes: number) => {
    startSleepTimer(minutes);
    toast(`Sleep timer set for ${sleepDuration(minutes)}`);
    onDone();
  };

  return (
    <>
      <MenuItem icon={<ChevronLeft size={14} />} onSelect={onBack}>
        Back
      </MenuItem>
      <MenuSeparator />
      <MenuHeader>
        {remaining !== null ? `Sleep timer · ${formatCountdown(remaining)} left` : afterTrack ? 'Sleep timer · after this song' : 'Sleep timer'}
      </MenuHeader>
      <MenuItem
        checked={afterTrack}
        onSelect={() => {
          sleepAfterThisSong();
          toast('Playback will stop after this song');
          onDone();
        }}
      >
        After this song
      </MenuItem>
      {SLEEP_PRESETS.map((minutes) => (
        <MenuItem key={minutes} checked={false} onSelect={() => choose(minutes)}>
          {sleepDuration(minutes)}
        </MenuItem>
      ))}
      <div className="flex items-center gap-2 rounded-[9px] px-2 py-1">
        <span className="inline-grid w-3.5 flex-none" />
        <button
          className="min-w-0 flex-1 truncate rounded-[7px] py-0.5 text-start type-body text-primary hover:bg-quinary"
          onClick={() => choose(customMinutes)}
        >
          Custom · {sleepDuration(customMinutes)}
        </button>
        <button
          className="grid size-6 flex-none place-items-center rounded-full text-secondary hover:bg-quinary hover:text-primary disabled:opacity-40"
          aria-label="Shorter"
          disabled={customMinutes <= CUSTOM_MIN}
          onClick={() => setCustomMinutes(customMinutes - CUSTOM_STEP)}
        >
          <Minus size={13} />
        </button>
        <button
          className="grid size-6 flex-none place-items-center rounded-full text-secondary hover:bg-quinary hover:text-primary disabled:opacity-40"
          aria-label="Longer"
          disabled={customMinutes >= CUSTOM_MAX}
          onClick={() => setCustomMinutes(customMinutes + CUSTOM_STEP)}
        >
          <Plus size={13} />
        </button>
      </div>
      <MenuSeparator />
      <MenuItem checked={fadeOut} description="Lowers the volume over the last 30 seconds" onSelect={() => setSleepFadeOut(!fadeOut)}>
        Fade out
      </MenuItem>
      {running && (
        <MenuItem
          destructive
          onSelect={() => {
            cancelSleepTimer();
            toast('Sleep timer off');
            onDone();
          }}
        >
          Turn off timer
        </MenuItem>
      )}
    </>
  );
}
