import { MAX_UPCOMING_QUEUE, PLAY_LEAD_MS, nowMs } from "./partyConstants.js";

export function newPlayback() {
  const now = nowMs();
  return {
    track: null,
    queue: [],
    queueIndex: -1,
    isPlaying: false,
    positionMs: 0,
    anchorMs: now,
    seq: 0,
    queueSeq: 0,
    updatedBy: null,
    updatedAtMs: now,
    startedBy: null,
    startedByName: null,
    autoplayEnabled: false,
    repeatMode: "off",
    shuffleEnabled: false,
    skipVotes: [],
    skipVoteEndsAtMs: 0,
  };
}

export function positionAt(playback, serverMs) {
  if (!playback.isPlaying) return playback.positionMs;
  const elapsed = Math.max(0, serverMs - playback.anchorMs);
  let pos = playback.positionMs + elapsed;
  const duration = playback.track?.durationMs;
  if (duration > 0 && pos > duration) pos = duration;
  return pos;
}

export function touchPlayback(playback, memberId) {
  playback.seq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

export function touchQueue(playback, memberId) {
  playback.queueSeq += 1;
  playback.updatedBy = memberId;
  playback.updatedAtMs = nowMs();
}

export function nearestIndexOf(queue, videoId, around) {
  if (around + 1 >= 0 && around + 1 < queue.length && queue[around + 1].videoId === videoId) {
    return around + 1;
  }
  if (around - 1 >= 0 && around - 1 < queue.length && queue[around - 1].videoId === videoId) {
    return around - 1;
  }
  let best = -1;
  let bestDistance = 0;
  queue.forEach((item, i) => {
    if (item.videoId !== videoId) return;
    let distance = i - around;
    if (distance < 0) distance = -distance * 2 + 1;
    if (best === -1 || distance < bestDistance) {
      best = i;
      bestDistance = distance;
    }
  });
  return best;
}

export function setTrack(playback, member, track, positionMs, isPlaying, queueIndex) {
  playback.skipVotes = [];
  playback.skipVoteEndsAtMs = 0;
  if (track && !(Number.isInteger(queueIndex) && playback.queue[queueIndex]?.videoId === track.videoId)) {
    const existing = nearestIndexOf(playback.queue, track.videoId, playback.queueIndex);
    if (existing === -1) {
      const insertAt = Math.min(playback.queueIndex + 1, playback.queue.length);
      const queued = { ...track, addedBy: track.addedBy || member.displayName };
      playback.queue.splice(Math.max(0, insertAt), 0, queued);
      queueIndex = Math.max(0, insertAt);
      touchQueue(playback, member.memberId);
    }
  }
  playback.track = track;
  playback.positionMs = Math.max(0, positionMs || 0);
  playback.isPlaying = Boolean(isPlaying && track);
  playback.anchorMs = nowMs() + (playback.isPlaying ? PLAY_LEAD_MS : 0);
  if (
    Number.isInteger(queueIndex) && queueIndex >= 0 && queueIndex < playback.queue.length &&
    track && playback.queue[queueIndex].videoId === track.videoId
  ) {
    playback.queueIndex = queueIndex;
  } else if (track) {
    playback.queueIndex = nearestIndexOf(playback.queue, track.videoId, playback.queueIndex);
  } else if (Number.isInteger(queueIndex)) {
    playback.queueIndex = queueIndex;
  }
  playback.startedBy = member.memberId;
  playback.startedByName = member.displayName;
  touchPlayback(playback, member.memberId);
}

export function setQueue(playback, member, queue, queueIndex) {
  const knownAddedBy = new Map(playback.queue.filter((t) => t.addedBy).map((t) => [t.videoId, t.addedBy]));
  queue = queue.map((t) => (t.addedBy || !knownAddedBy.has(t.videoId) ? t : { ...t, addedBy: knownAddedBy.get(t.videoId) }));
  if (playback.track) {
    if (queueIndex < 0 || queueIndex >= queue.length || queue[queueIndex].videoId !== playback.track.videoId) {
      queueIndex = nearestIndexOf(queue, playback.track.videoId, queueIndex);
    }
  }
  if (queueIndex >= 0 && queueIndex < queue.length) {
    const pastAndCurrent = queue.slice(0, queueIndex + 1);
    const upcoming = queue.slice(queueIndex + 1, queueIndex + 1 + MAX_UPCOMING_QUEUE);
    playback.queue = [...pastAndCurrent, ...upcoming];
    playback.queueIndex = queueIndex;
  } else {
    playback.queue = queue.slice(0, 1 + MAX_UPCOMING_QUEUE);
    playback.queueIndex =
      queueIndex >= 0 && queueIndex < playback.queue.length ? queueIndex : -1;
  }
  touchQueue(playback, member.memberId);
}

export function withoutQueuedAutoplay(queue, queueIndex, tracks) {
  const waiting = new Set();
  for (let i = queueIndex + 1; i < queue.length; i++) {
    if (i >= 0) waiting.add(queue[i].videoId);
  }
  const out = [];
  for (const track of tracks) {
    if (!track) continue;
    if (track.fromAutoplay) {
      if (waiting.has(track.videoId)) continue;
      waiting.add(track.videoId);
    }
    out.push(track);
  }
  return out;
}

export function addUpcoming(playback, member, tracks, playNext) {
  let currentUpcoming = playback.queueIndex >= 0
    ? Math.max(0, playback.queue.length - 1 - playback.queueIndex)
    : playback.queue.length;
  const slotsLeft = MAX_UPCOMING_QUEUE - currentUpcoming;
  if (slotsLeft <= 0) return [false, "queue_full"];
  let toAdd = withoutQueuedAutoplay(playback.queue, playback.queueIndex, tracks);
  if (toAdd.length === 0 && tracks.length > 0) return [true, ""];
  toAdd = toAdd.slice(0, slotsLeft);
  if (toAdd.length === 0) return [false, "no_tracks"];
  if (playNext && playback.queueIndex >= 0 && playback.queueIndex < playback.queue.length) {
    playback.queue.splice(playback.queueIndex + 1, 0, ...toAdd);
  } else {
    playback.queue.push(...toAdd);
  }
  touchQueue(playback, member.memberId);
  return [true, ""];
}

export function upcomingIndexOf(playback, videoId) {
  for (let i = playback.queueIndex + 1; i < playback.queue.length; i++) {
    if (i >= 0 && playback.queue[i].videoId === videoId) return i;
  }
  return -1;
}

export function playbackWire(playback, serverMs) {
  return {
    seq: playback.seq,
    track: playback.track,
    queueSeq: playback.queueSeq,
    queueIndex: playback.queueIndex,
    queueLength: playback.queue.length,
    isPlaying: playback.isPlaying,
    positionMs: playback.positionMs,
    anchorMs: playback.anchorMs,
    effectivePositionMs: positionAt(playback, serverMs),
    updatedBy: playback.updatedBy,
    startedBy: playback.startedBy,
    startedByName: playback.startedByName,
    autoplayEnabled: playback.autoplayEnabled,
    repeatMode: playback.repeatMode || "off",
    skipVotes: (playback.skipVotes || []).length,
    skipVoters: playback.skipVotes || [],
    skipVoteEndsAtMs: playback.skipVoteEndsAtMs || 0,
    shuffleEnabled: Boolean(playback.shuffleEnabled),
    updatedAtMs: playback.updatedAtMs,
  };
}

export function queueWire(playback) {
  return { seq: playback.queueSeq, index: playback.queueIndex, items: playback.queue };
}
