import type { DiscordPresenceOptions } from '@lilybloom/shared/bridge';
import {
  useDiscord,
  useDiscordConnect,
  useDiscordDisconnect,
  useDiscordEnabled,
  useDiscordOptions,
  type DiscordStatus,
} from '@/extension/useDiscord';
import { Select } from '@/components/Select';
import { settingsUi } from '../settingsStyles';
import { Toggle } from './toggle';

export function DiscordIntegration() {
  const status = useDiscord();
  const connect = useDiscordConnect();
  const disconnect = useDiscordDisconnect();
  const text = discordText(status);
  if (status.state !== 'ready' || !status.discord.available) return <span className={settingsUi.value}>{text}</span>;
  const connected = status.discord.connected;
  return (
    <span className={settingsUi.value}>
      <span title={status.discord.problem ?? undefined}>{text}</span>
      <button
        className={settingsUi.inlineButton}
        onClick={() => (connected ? disconnect.mutate() : connect.mutate())}
        disabled={connect.isPending || disconnect.isPending}
      >
        {connected ? 'Disconnect' : 'Connect'}
      </button>
    </span>
  );
}

function discordText(status: DiscordStatus): string {
  if (status.state === 'checking') return 'Checking…';
  if (status.state === 'unavailable') return 'Not in this build of the extension';
  const { available, connected, enabled, user, gateway, problem } = status.discord;
  if (!available) return 'Not in this build of the extension';
  if (!connected || !user) return 'Not connected';
  if (!enabled) return `${user.name} · presence off`;
  if (gateway === 'error') return problem ?? 'Couldn’t connect';
  if (gateway === 'ready') return `${user.name} · showing what you play`;
  if (gateway === 'connecting') return `${user.name} · connecting…`;
  return `${user.name} · on`;
}

const ACTIVITY_TYPES: { value: DiscordPresenceOptions['activityType']; label: string }[] = [
  { value: 'listening', label: 'Listening to' },
  { value: 'playing', label: 'Playing' },
  { value: 'watching', label: 'Watching' },
  { value: 'competing', label: 'Competing in' },
];

const STATUSES: { value: DiscordPresenceOptions['status']; label: string }[] = [
  { value: 'online', label: 'Online' },
  { value: 'idle', label: 'Idle' },
  { value: 'dnd', label: 'Do Not Disturb' },
  { value: 'invisible', label: 'Invisible' },
];

/** Discord presence (prompt §7.3): opt-in, with the one-line warning. */
export function DiscordSettings() {
  const status = useDiscord();
  const setEnabled = useDiscordEnabled();
  const options = useDiscordOptions((s) => s.options);
  const set = useDiscordOptions((s) => s.set);
  if (status.state !== 'ready' || !status.discord.available || !status.discord.connected) return null;
  const on = status.discord.enabled;
  return (
    <>
      <section className={settingsUi.group}>
        <Toggle label="Show what you’re playing" checked={on} onChange={(v) => setEnabled.mutate(v)} />
        {on && (
          <>
            <label className={settingsUi.controlRow}>
              <span>Activity</span>
              <Select
                label="Activity"
                value={options.activityType}
                options={ACTIVITY_TYPES}
                onChange={(activityType) => set({ activityType })}
              />
            </label>
            <label className={settingsUi.controlRow}>
              <span>Name</span>
              <input
                className={settingsUi.input}
                placeholder="LilyBloom Music"
                value={options.activityName}
                onChange={(e) => set({ activityName: e.currentTarget.value })}
              />
            </label>
            <label className={settingsUi.controlRow}>
              <span>Status</span>
              <Select label="Status" value={options.status} options={STATUSES} onChange={(status) => set({ status })} />
            </label>
            <Toggle
              label="Lead with the song"
              detail="Member lists show the song title instead of the artist."
              checked={options.useDetails}
              onChange={(v) => set({ useDetails: v })}
            />
            <Toggle label="Listen button" checked={options.button1Visible} onChange={(v) => set({ button1Visible: v })} />
            {options.button1Visible && (
              <label className={settingsUi.controlRow}>
                <span>Listen button text</span>
                <input
                  className={settingsUi.input}
                  placeholder="Listen on YouTube Music"
                  value={options.button1Text}
                  onChange={(e) => set({ button1Text: e.currentTarget.value })}
                />
              </label>
            )}
            <Toggle label="LilyBloom Music button" checked={options.button2Visible} onChange={(v) => set({ button2Visible: v })} />
            {options.button2Visible && (
              <label className={settingsUi.controlRow}>
                <span>LilyBloom Music button text</span>
                <input
                  className={settingsUi.input}
                  placeholder="Visit LilyBloom Music"
                  value={options.button2Text}
                  onChange={(e) => set({ button2Text: e.currentTarget.value })}
                />
              </label>
            )}
          </>
        )}
      </section>
      <p className={settingsUi.footer}>
        This uses your Discord account’s own token, which Discord’s terms don’t allow. Button text can use {'{song_name}'},{' '}
        {'{artist_name}'} and {'{album_name}'}.
      </p>
    </>
  );
}
