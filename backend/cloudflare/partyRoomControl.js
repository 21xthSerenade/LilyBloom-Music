// Playback and membership control actions for PartyRoom; the room is passed in explicitly.

import {
  PLAY_LEAD_MS,
  SKIP_VOTE_WINDOW_MS,
  MAX_UPCOMING_QUEUE,
  CONTROL_ACTIONS,
  nowMs,
  trackFromWire,
  positionAt,
  touchPlayback,
  touchQueue,
  setTrack,
  setQueue,
  addUpcoming,
} from "./partyCore.js";

export function applyControl(room, member, action, frame) {
  const playback = room.state.playback;
  if (CONTROL_ACTIONS.has(action) && room.state.hostOnlyControl && !member.isHost && !member.isCoHost) {
    return [false, "host_only", "Only the host can control the music in this party."];
  }
  const positionMs = typeof frame.positionMs === "number" ? Math.floor(frame.positionMs) : null;
  switch (action) {
    case "play": {
      const startAt = Math.max(0, positionMs ?? positionAt(playback, nowMs()));
      playback.positionMs = startAt;
      playback.isPlaying = true;
      playback.anchorMs = nowMs() + PLAY_LEAD_MS;
      touchPlayback(playback, member.memberId);
      return [true];
    }
    case "pause": {
      playback.positionMs = Math.max(0, positionMs ?? positionAt(playback, nowMs()));
      playback.isPlaying = false;
      playback.anchorMs = nowMs();
      touchPlayback(playback, member.memberId);
      return [true];
    }
    case "seek": {
      if (positionMs == null) return [false, "missing_position", "seek requires positionMs"];
      playback.positionMs = Math.max(0, positionMs);
      playback.anchorMs = nowMs() + (playback.isPlaying ? PLAY_LEAD_MS : 0);
      touchPlayback(playback, member.memberId);
      return [true];
    }
    case "setTrack": {
      const track = trackFromWire(frame.track);
      if (!track) return [false, "invalid_track", "Track must include videoId"];
      setTrack(
        playback,
        member,
        track,
        positionMs ?? 0,
        frame.isPlaying !== false,
        Number.isInteger(frame.queueIndex) ? frame.queueIndex : null,
      );
      return [true];
    }
    case "setQueue": {
      const tracks = (Array.isArray(frame.queue) ? frame.queue : [])
        .map(trackFromWire)
        .filter(Boolean);
      setQueue(playback, member, tracks, Number.isInteger(frame.queueIndex) ? frame.queueIndex : -1);
      return [true];
    }
    case "queueAdd": {
      let tracks = [];
      if (frame.track) {
        const track = trackFromWire(frame.track);
        if (track) tracks = [track];
      } else if (Array.isArray(frame.tracks)) {
        tracks = frame.tracks.map(trackFromWire).filter(Boolean);
      }
      tracks.forEach((t) => { if (!t.addedBy) t.addedBy = member.displayName; });
      const [ok, reason] = addUpcoming(playback, member, tracks, frame.playNext === true);
      if (!ok) {
        return [false, reason, reason === "queue_full"
          ? `Queue is full (maximum ${MAX_UPCOMING_QUEUE} upcoming songs).`
          : "Could not add track to queue."];
      }
      return [true];
    }
    case "queueRemove": {
      let videoId = String(frame.videoId || "");
      if (!videoId && Number.isInteger(frame.index)) {
        videoId = playback.queue[frame.index]?.videoId || "";
      }
      if (!videoId) return [false, "missing_track", "queueRemove requires videoId or index"];
      let match = Number.isInteger(frame.index) && frame.index > playback.queueIndex &&
        playback.queue[frame.index]?.videoId === videoId ? frame.index : -1;
      if (match === -1) {
        match = playback.queue.findIndex(
          (track, i) => i > playback.queueIndex && track.videoId === videoId,
        );
      }
      if (match === -1) {
        return [false, "not_found", "Track cannot be removed from the queue"];
      }
      playback.queue.splice(match, 1);
      if (playback.queueIndex > match) playback.queueIndex -= 1;
      touchQueue(playback, member.memberId);
      return [true];
    }
    case "queueClear": {
      if (playback.queueIndex >= 0) {
        if (playback.queue.length <= playback.queueIndex + 1) {
          return [false, "no_upcoming", "No upcoming tracks to clear"];
        }
        playback.queue = playback.queue.slice(0, playback.queueIndex + 1);
      } else {
        if (playback.queue.length === 0) return [false, "no_upcoming", "No upcoming tracks to clear"];
        playback.queue = [];
      }
      touchQueue(playback, member.memberId);
      return [true];
    }
    case "queueMove": {
      let fromIndex = frame.fromIndex;
      const toIndex = frame.toIndex;
      if (!Number.isInteger(fromIndex) || !Number.isInteger(toIndex)) {
        return [false, "missing_indices", "queueMove requires fromIndex and toIndex"];
      }
      const videoId = String(frame.videoId || "");
      if (videoId && !(fromIndex >= 0 && fromIndex < playback.queue.length &&
          playback.queue[fromIndex].videoId === videoId)) {
        const match = playback.queue.findIndex(
          (track, i) => i > playback.queueIndex && track.videoId === videoId,
        );
        if (match === -1) return [false, "invalid_move", "Invalid queue move indices"];
        fromIndex = match;
      }
      if (fromIndex < 0 || fromIndex >= playback.queue.length ||
          toIndex < 0 || toIndex >= playback.queue.length ||
          fromIndex <= playback.queueIndex || toIndex <= playback.queueIndex) {
        return [false, "invalid_move", "Invalid queue move indices"];
      }
      if (fromIndex !== toIndex) {
        const currentId = playback.queue[playback.queueIndex]?.videoId;
        const [item] = playback.queue.splice(fromIndex, 1);
        playback.queue.splice(toIndex, 0, item);
        if (currentId) {
          playback.queueIndex = playback.queue.findIndex(
            (track) => track.videoId === currentId,
          );
        }
        touchQueue(playback, member.memberId);
      }
      return [true];
    }
    case "next":
    case "previous": {
      let target = playback.queueIndex + (action === "next" ? 1 : -1);
      if (action === "next" && playback.repeatMode === "one" && playback.track) {
        target = playback.queueIndex;
      } else if (target >= playback.queue.length && playback.repeatMode === "all" && playback.queue.length) {
        target = 0;
      } else if (target < 0 && playback.repeatMode === "all" && playback.queue.length) {
        target = playback.queue.length - 1;
      }
      if (target < 0 || target >= playback.queue.length) {
        return [false, action === "next" ? "end_of_queue" : "start_of_queue",
          action === "next" ? "Already at the end of the queue." : "Already at the beginning of the queue."];
      }
      playback.skipVotes = [];
      playback.skipVoteEndsAtMs = 0;
      setTrack(playback, member, playback.queue[target], 0, true, target);
      return [true];
    }
    case "shuffleQueue": {
      playback.shuffleEnabled = !playback.shuffleEnabled;
      if (playback.shuffleEnabled) {
        const start = Math.max(0, playback.queueIndex + 1);
        for (let i = playback.queue.length - 1; i > start; i--) {
          const j = start + Math.floor(Math.random() * (i - start + 1));
          [playback.queue[i], playback.queue[j]] = [playback.queue[j], playback.queue[i]];
        }
        touchQueue(playback, member.memberId);
      }
      touchPlayback(playback, member.memberId);
      return [true];
    }
    case "setRepeat": {
      if (!["off", "one", "all"].includes(frame.mode)) {
        return [false, "invalid_repeat", "Repeat mode must be off, one, or all."];
      }
      playback.repeatMode = frame.mode;
      touchPlayback(playback, member.memberId);
      return [true];
    }
    case "voteSkip": {
      if (!playback.track) return [false, "no_track", "Nothing is playing."];
      // A vote cast on the previous song can arrive after the skip it helped cause.
      if (frame.videoId !== playback.track.videoId) {
        return [true, null, null, true];
      }
      playback.skipVotes = playback.skipVotes || [];
      if (playback.skipVotes.includes(member.memberId)) {
        return [true, null, null, true];
      }
      if (!playback.skipVoteEndsAtMs || playback.skipVoteEndsAtMs <= nowMs()) {
        playback.skipVotes = [];
        playback.skipVoteEndsAtMs = nowMs() + SKIP_VOTE_WINDOW_MS;
        room.scheduleAlarm().catch(() => {});
      }
      playback.skipVotes.push(member.memberId);
      const connected = Math.max(1, room.connectedMemberIds().size);
      const needed = Math.floor(connected / 2) + 1;
      if (playback.skipVotes.length >= needed) {
        playback.skipVotes = [];
        playback.skipVoteEndsAtMs = 0;
        let target = playback.queueIndex + 1;
        if (target < 0) target = 0;
        if (target >= playback.queue.length && playback.repeatMode === "all" && playback.queue.length) target = 0;
        if (target >= 0 && target < playback.queue.length) {
          setTrack(playback, member, playback.queue[target], 0, true, target);
        }
      }
      return [true];
    }
    case "setMaxMembers": {
      if (!member.isHost) return [false, "host_only", "Only the host can change the party size."];
      return [true];
    }
    case "setAutoplay": {
      if (typeof frame.enabled !== "boolean") {
        return [false, "invalid_autoplay", "AutoPlay must be enabled or disabled."];
      }
      if (playback.autoplayEnabled !== frame.enabled) {
        playback.autoplayEnabled = frame.enabled;
        playback.updatedBy = member.memberId;
        playback.updatedAtMs = nowMs();
      }
      return [true];
    }
    case "setHostOnlyControl": {
      if (typeof frame.enabled !== "boolean") {
        return [false, "invalid_control_policy", "Host-only control must be enabled or disabled."];
      }
      if (!member.isHost) {
        return [false, "host_only", "Only the host can change who controls the music."];
      }
      room.state.hostOnlyControl = frame.enabled;
      return [true];
    }
    case "setCoHost": {
      if (!member.isHost) return [false, "host_only", "Only the host can choose the co-host."];
      const targetId = String(frame.memberId || "");
      const target = room.state.members[targetId];
      if (!target || target.isHost) {
        return [false, "invalid_member", "Choose another listener as co-host."];
      }
      const enabled = frame.enabled !== false;
      for (const m of Object.values(room.state.members)) m.isCoHost = false;
      target.isCoHost = enabled;
      return [true];
    }
    case "kick": {
      const targetId = String(frame.memberId || "");
      if (!member.isHost && !member.isCoHost) return [false, "host_only", "Only the host or co-host can remove listeners."];
      const target = room.state.members[targetId];
      if (!targetId || targetId === member.memberId || target?.isHost) {
        return [false, "invalid_member", "Choose another listener to remove."];
      }
      room.state.banned ||= [];
      if (target.deviceId) room.state.banned.push(`d:${target.deviceId}`);
      if (target.userId) room.state.banned.push(`u:${target.userId}`);
      room.state.bannedMembers ||= [];
      room.state.bannedMembers = room.state.bannedMembers.filter((e) => e.memberId !== targetId);
      room.state.bannedMembers.push({
        memberId: targetId,
        displayName: target.displayName,
        avatarUrl: target.avatarUrl || null,
        deviceId: target.deviceId || "",
        userId: target.userId || "",
      });
      if (!room.removeMember(targetId)) {
        return [false, "not_found", "That listener is no longer in this party."];
      }
      room.sendTo(targetId, {
        type: "bye",
        reason: "kicked",
        message: "The host removed you from this party.",
      });
      room.closeMemberSockets(targetId);
      return [true];
    }
    case "unban": {
      if (!member.isHost && !member.isCoHost) return [false, "host_only", "Only the host or co-host can unban listeners."];
      const targetId = String(frame.memberId || "");
      const entry = (room.state.bannedMembers || []).find((e) => e.memberId === targetId);
      if (!entry) return [false, "not_found", "That listener is not banned."];
      room.state.bannedMembers = room.state.bannedMembers.filter((e) => e.memberId !== targetId);
      room.state.banned = (room.state.banned || []).filter(
        (k) => k !== `d:${entry.deviceId}` && k !== `u:${entry.userId}`,
      );
      return [true];
    }
    default:
      return [false, "unknown_action", `Unknown control action '${action}'`];
  }
}
