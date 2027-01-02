import type { QueueEntry } from '@/playback/queue/timeline';

export function positions(queue: readonly QueueEntry[]): Map<string, number> {
  return new Map(queue.map((e, i) => [e.entryId, i]));
}
