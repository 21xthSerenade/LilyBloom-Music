import { create } from 'zustand';
import { ytAuthSnapshot } from '@/extension/useYtAuth';

/** AppSettings.youtubePremiumAudio: the listener's word that their YouTube account has Premium. */
const KEY = 'lilybloom:youtube-premium-audio';

interface PremiumState {
  enabled: boolean;
  setEnabled: (on: boolean) => void;
}

export const useYoutubePremium = create<PremiumState>()((set) => ({
  enabled: localStorage.getItem(KEY) === '1',
  setEnabled: (enabled) => {
    localStorage.setItem(KEY, enabled ? '1' : '0');
    set({ enabled });
  },
}));

/** Whether a YouTube resolve should start signed in for Premium's Opus: the setting is on and there's a session to use. */
export function premiumRouteActive(): boolean {
  return useYoutubePremium.getState().enabled && ytAuthSnapshot().signedIn;
}
