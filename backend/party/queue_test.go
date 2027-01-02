package party

import (
	"fmt"
	"testing"
)

func TestQueueUpcoming25Limit(t *testing.T) {
	ps := NewPlaybackState()
	current := &Track{VideoId: "now_playing", Title: "Now Playing"}
	ps.SetTrack(nil, current, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{current}, 0)

	// Add 20 tracks
	var tracks []*Track
	for i := 0; i < 20; i++ {
		tracks = append(tracks, &Track{VideoId: fmt.Sprintf("track_%d", i), Title: fmt.Sprintf("Title %d", i)})
	}
	ok, reason := ps.AddUpcoming(nil, tracks, false)
	if !ok {
		t.Fatalf("Expected AddUpcoming to succeed for 20 tracks, failed: %s", reason)
	}
	if len(ps.Queue) != 21 {
		t.Fatalf("Expected 21 tracks in queue, got %d", len(ps.Queue))
	}

	var more []*Track
	for i := 20; i < 30; i++ {
		more = append(more, &Track{VideoId: fmt.Sprintf("track_%d", i), Title: fmt.Sprintf("Title %d", i)})
	}
	ok, _ = ps.AddUpcoming(nil, more, false)
	if !ok {
		t.Fatalf("Expected partial addition to fill upcoming queue up to 25")
	}
	// Total queue must be 1 playing + 25 upcoming = 26
	if len(ps.Queue) != 26 {
		t.Fatalf("Expected 26 total tracks, got %d", len(ps.Queue))
	}

	extra := []*Track{{VideoId: "overflow", Title: "Overflow"}}
	ok, reason = ps.AddUpcoming(nil, extra, false)
	if ok {
		t.Fatalf("Expected AddUpcoming to fail when 25 upcoming tracks exist")
	}
	if reason != "queue_full" {
		t.Fatalf("Expected reason queue_full, got %s", reason)
	}
}

func TestQueueRemoveAndClear(t *testing.T) {
	ps := NewPlaybackState()
	current := &Track{VideoId: "curr", Title: "Current"}
	t1 := &Track{VideoId: "t1", Title: "T1"}
	t2 := &Track{VideoId: "t2", Title: "T2"}

	ps.SetTrack(nil, current, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{current, t1, t2}, 0)

	// Remove t1
	if !ps.RemoveUpcoming(nil, "t1") {
		t.Fatalf("RemoveUpcoming failed for t1")
	}
	if len(ps.Queue) != 2 {
		t.Fatalf("Expected queue length 2 after removal, got %d", len(ps.Queue))
	}

	// Cannot remove playing track
	if ps.RemoveUpcoming(nil, "curr") {
		t.Fatalf("RemoveUpcoming should not allow removing currently playing track")
	}

	// Clear upcoming
	if !ps.ClearUpcoming(nil) {
		t.Fatalf("ClearUpcoming failed")
	}
	if len(ps.Queue) != 1 || ps.Queue[0].VideoId != "curr" {
		t.Fatalf("ClearUpcoming should preserve currently playing track, got len %d", len(ps.Queue))
	}
}

func TestQueueStep(t *testing.T) {
	ps := NewPlaybackState()
	t1 := &Track{VideoId: "t1", Title: "T1"}
	t2 := &Track{VideoId: "t2", Title: "T2"}
	ps.SetTrack(nil, t1, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{t1, t2}, 0)

	name := "Alice"
	if !ps.Step(nil, 1, &name) {
		t.Fatalf("Step forward failed")
	}
	if ps.QueueIndex != 1 || ps.Track.VideoId != "t2" {
		t.Fatalf("Expected playing track t2 at index 1, got %v at index %d", ps.Track, ps.QueueIndex)
	}

	// Cannot step forward past end of queue
	if ps.Step(nil, 1, &name) {
		t.Fatalf("Expected Step forward past end to fail")
	}
}

func TestQueueMoveUpcoming(t *testing.T) {
	ps := NewPlaybackState()
	t0 := &Track{VideoId: "t0", Title: "T0"}
	t1 := &Track{VideoId: "t1", Title: "T1"}
	t2 := &Track{VideoId: "t2", Title: "T2"}
	t3 := &Track{VideoId: "t3", Title: "T3"}

	ps.SetTrack(nil, t0, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{t0, t1, t2, t3}, 0)

	memberId := "mem-1"
	origSeq := ps.QueueSeq

	// 1. Move playing track (index 0) must fail
	if ps.MoveUpcoming(&memberId, 0, 2, "") {
		t.Fatalf("MoveUpcoming should not allow moving playing track at index 0")
	}

	// 2. Target index <= QueueIndex must fail
	if ps.MoveUpcoming(&memberId, 2, 0, "") {
		t.Fatalf("MoveUpcoming should not allow moving into playing position at index 0")
	}

	// 3. Move t1 (index 1) to index 3 (end)
	if !ps.MoveUpcoming(&memberId, 1, 3, "") {
		t.Fatalf("MoveUpcoming 1->3 failed")
	}
	if ps.QueueSeq != origSeq+1 {
		t.Fatalf("Expected QueueSeq increment, got %d vs %d", ps.QueueSeq, origSeq+1)
	}
	// Expected order: t0 (playing), t2, t3, t1
	expected := []string{"t0", "t2", "t3", "t1"}
	for i, exp := range expected {
		if ps.Queue[i].VideoId != exp {
			t.Fatalf("Expected index %d to be %s, got %s", i, exp, ps.Queue[i].VideoId)
		}
	}

	// 4. Move t1 backward from index 3 to index 1
	if !ps.MoveUpcoming(&memberId, 3, 1, "") {
		t.Fatalf("MoveUpcoming 3->1 failed")
	}
	// Expected order restored: t0, t1, t2, t3
	expectedRestored := []string{"t0", "t1", "t2", "t3"}
	for i, exp := range expectedRestored {
		if ps.Queue[i].VideoId != exp {
			t.Fatalf("Expected index %d to be %s, got %s", i, exp, ps.Queue[i].VideoId)
		}
	}

	if !ps.MoveUpcoming(&memberId, 0, 3, "t2") {
		t.Fatalf("MoveUpcoming with videoId 't2' failed")
	}
	expectedVideoId := []string{"t0", "t1", "t3", "t2"}
	for i, exp := range expectedVideoId {
		if ps.Queue[i].VideoId != exp {
			t.Fatalf("Expected index %d to be %s, got %s", i, exp, ps.Queue[i].VideoId)
		}
	}

	// 6. Unknown videoId must fail
	if ps.MoveUpcoming(&memberId, 1, 2, "unknown-id") {
		t.Fatalf("MoveUpcoming with unknown videoId should fail")
	}

	// 7. Out of bounds index must fail
	if ps.MoveUpcoming(&memberId, 1, 10, "") {
		t.Fatalf("MoveUpcoming with out-of-bounds target index should fail")
	}

	if !ps.MoveUpcoming(&memberId, 2, 2, "") {
		t.Fatalf("MoveUpcoming no-op should succeed")
	}
}

func TestQueueOperationsDoNotIncrementPlaybackSeq(t *testing.T) {
	ps := NewPlaybackState()
	t0 := &Track{VideoId: "t0", Title: "T0"}
	t1 := &Track{VideoId: "t1", Title: "T1"}
	t2 := &Track{VideoId: "t2", Title: "T2"}
	t3 := &Track{VideoId: "t3", Title: "T3"}

	ps.SetTrack(nil, t0, 0, true, nil, nil)
	playbackSeq := ps.Seq

	memberId := "mem-1"

	// 1. SetQueue
	ps.SetQueue(&memberId, []*Track{t0, t1, t2, t3}, 0)
	if ps.Seq != playbackSeq {
		t.Fatalf("SetQueue should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
	if ps.QueueSeq == 0 {
		t.Fatalf("SetQueue must increment QueueSeq")
	}

	// 2. MoveUpcoming
	qSeq := ps.QueueSeq
	if !ps.MoveUpcoming(&memberId, 1, 2, "") {
		t.Fatalf("MoveUpcoming failed")
	}
	if ps.Seq != playbackSeq {
		t.Fatalf("MoveUpcoming should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
	if ps.QueueSeq != qSeq+1 {
		t.Fatalf("MoveUpcoming must increment QueueSeq")
	}

	// 3. AddUpcoming
	t4 := &Track{VideoId: "t4", Title: "T4"}
	qSeq = ps.QueueSeq
	ok, _ := ps.AddUpcoming(&memberId, []*Track{t4}, false)
	if !ok {
		t.Fatalf("AddUpcoming failed")
	}
	if ps.Seq != playbackSeq {
		t.Fatalf("AddUpcoming should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
	if ps.QueueSeq != qSeq+1 {
		t.Fatalf("AddUpcoming must increment QueueSeq")
	}

	// 4. RemoveUpcoming
	qSeq = ps.QueueSeq
	if !ps.RemoveUpcoming(&memberId, "t4") {
		t.Fatalf("RemoveUpcoming failed")
	}
	if ps.Seq != playbackSeq {
		t.Fatalf("RemoveUpcoming should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
	if ps.QueueSeq != qSeq+1 {
		t.Fatalf("RemoveUpcoming must increment QueueSeq")
	}

	// 5. ClearUpcoming
	qSeq = ps.QueueSeq
	if !ps.ClearUpcoming(&memberId) {
		t.Fatalf("ClearUpcoming failed")
	}
	if ps.Seq != playbackSeq {
		t.Fatalf("ClearUpcoming should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
	if ps.QueueSeq != qSeq+1 {
		t.Fatalf("ClearUpcoming must increment QueueSeq")
	}

	// 6. SetAutoplay
	ps.SetAutoplay(&memberId, true)
	if ps.Seq != playbackSeq {
		t.Fatalf("SetAutoplay should not increment playback Seq, got %d vs %d", ps.Seq, playbackSeq)
	}
}
