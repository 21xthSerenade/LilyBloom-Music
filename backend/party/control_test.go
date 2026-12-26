package party

import (
	"fmt"
	"strings"
	"testing"
)

func TestHostOnlyControlIsHostOnly(t *testing.T) {
	p := NewParty("TEST13")
	host, err := p.Join("u1", "d1", "Host", nil, "")
	if err != nil {
		t.Fatalf("host join failed: %v", err)
	}
	listener, err := p.Join("u2", "d2", "Listener", nil, "")
	if err != nil {
		t.Fatalf("listener join failed: %v", err)
	}

	if err := p.SetHostOnlyControl(listener, true); err == nil {
		t.Fatalf("expected a listener to be refused")
	} else if pe, ok := err.(*PartyError); !ok || pe.Code != "host_only" {
		t.Errorf("expected host_only, got %v", err)
	}
	if p.HostOnlyControl {
		t.Errorf("a refused request must not have taken effect")
	}

	if err := p.SetHostOnlyControl(host, true); err != nil {
		t.Fatalf("host was refused: %v", err)
	}
	if !p.HostOnlyControl {
		t.Errorf("the host's request did not take effect")
	}
}

func TestMayControlFollowsTheSetting(t *testing.T) {
	p := NewParty("TEST14")
	host, _ := p.Join("u1", "d1", "Host", nil, "")
	listener, _ := p.Join("u2", "d2", "Listener", nil, "")

	if !p.MayControl(listener) {
		t.Errorf("an open party must let a listener control it")
	}

	if err := p.SetHostOnlyControl(host, true); err != nil {
		t.Fatalf("host was refused: %v", err)
	}
	if p.MayControl(listener) {
		t.Errorf("a locked party must not let a listener control it")
	}
	if !p.MayControl(host) {
		t.Errorf("the host is never locked out of their own party")
	}

	if err := p.SetHostOnlyControl(host, false); err != nil {
		t.Fatalf("host was refused: %v", err)
	}
	if !p.MayControl(listener) {
		t.Errorf("handing control back must restore it")
	}
}

func TestHostOnlyControlPassesToTheNewHost(t *testing.T) {
	p := NewParty("TEST15")
	host, _ := p.Join("u1", "d1", "Host", nil, "")
	listener, _ := p.Join("u2", "d2", "Listener", nil, "")
	if err := p.SetHostOnlyControl(host, true); err != nil {
		t.Fatalf("host was refused: %v", err)
	}

	p.Remove(host.MemberId)
	if !listener.IsHost {
		t.Fatalf("the remaining member was not promoted")
	}
	if !p.HostOnlyControl {
		t.Errorf("the setting belongs to the party, not to whoever set it")
	}
	if !p.MayControl(listener) {
		t.Errorf("the new host must be able to control their own party")
	}
}

func TestHostOnlyControlTravelsOnTheSnapshot(t *testing.T) {
	p := NewParty("TEST16")
	host, _ := p.Join("u1", "d1", "Host", nil, "")

	if wire := p.ToWire(); wire["hostOnlyControl"] != false {
		t.Errorf("a new party must report itself unlocked, got %v", wire["hostOnlyControl"])
	}
	if err := p.SetHostOnlyControl(host, true); err != nil {
		t.Fatalf("host was refused: %v", err)
	}
	if wire := p.ToWire(); wire["hostOnlyControl"] != true {
		t.Errorf("a joining device must learn the party is locked, got %v", wire["hostOnlyControl"])
	}
}

func TestQueueAddSkipsAutoplayAlreadyWaiting(t *testing.T) {
	ps := NewPlaybackState()
	current := &Track{VideoId: "curr"}
	ps.SetTrack(nil, current, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{current}, 0)

	var batch []*Track
	for i := 0; i < 10; i++ {
		batch = append(batch, &Track{VideoId: fmt.Sprintf("a%d", i), FromAutoplay: true})
	}
	if ok, reason := ps.AddUpcoming(nil, batch, false); !ok {
		t.Fatalf("first batch refused: %s", reason)
	}
	seq := ps.QueueSeq
	if ok, reason := ps.AddUpcoming(nil, batch, false); !ok {
		t.Fatalf("a batch that is already queued should succeed as a no-op, got %s", reason)
	}
	if len(ps.Queue) != 11 {
		t.Fatalf("expected the station once (11 rows), got %d", len(ps.Queue))
	}
	if ps.QueueSeq != seq {
		t.Fatalf("a no-op top-up should not bump the queue seq")
	}

	manual := []*Track{{VideoId: "a0"}}
	if ok, _ := ps.AddUpcoming(nil, manual, false); !ok || len(ps.Queue) != 12 {
		t.Fatalf("a manual duplicate should be queued, got len %d", len(ps.Queue))
	}
}

func TestQueueIndexPrefersTheCopyAtTheNeedle(t *testing.T) {
	ps := NewPlaybackState()
	x := &Track{VideoId: "x"}
	a := &Track{VideoId: "a"}
	b := &Track{VideoId: "b"}
	ps.SetTrack(nil, x, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{x, a, x, b}, 2)
	if ps.QueueIndex != 2 {
		t.Fatalf("setQueue should keep the sender's index for the playing track, got %d", ps.QueueIndex)
	}

	ps.SetTrack(nil, b, 0, true, nil, nil)
	if ps.QueueIndex != 3 {
		t.Fatalf("expected b at 3, got %d", ps.QueueIndex)
	}
	ps.SetTrack(nil, x, 0, true, nil, nil)
	if ps.QueueIndex != 2 {
		t.Fatalf("expected x at 2, got %d", ps.QueueIndex)
	}
	wrong := 0
	ps.SetTrack(nil, b, 0, true, &wrong, nil)
	if ps.QueueIndex != 3 {
		t.Fatalf("expected b at 3 despite a stale index, got %d", ps.QueueIndex)
	}
}

func TestQueueRemoveAndMoveActOnTheUpcomingCopy(t *testing.T) {
	ps := NewPlaybackState()
	x := &Track{VideoId: "x"}
	a := &Track{VideoId: "a"}
	b := &Track{VideoId: "b"}
	ps.SetTrack(nil, a, 0, true, nil, nil)
	ps.SetQueue(nil, []*Track{x, a, x, b}, 1)

	if !ps.MoveUpcoming(nil, 2, 3, "x") {
		t.Fatalf("moving the upcoming x should succeed")
	}
	if got := videoIds(ps.Queue); got != "x,a,b,x" {
		t.Fatalf("expected x,a,b,x after the move, got %s", got)
	}

	if !ps.RemoveUpcoming(nil, "x") {
		t.Fatalf("removing the upcoming x should succeed")
	}
	if got := videoIds(ps.Queue); got != "x,a,b" || ps.QueueIndex != 1 {
		t.Fatalf("expected x,a,b with a at 1, got %s at %d", got, ps.QueueIndex)
	}

	if ps.RemoveUpcoming(nil, "x") {
		t.Fatalf("a track that is only in history should not be removable")
	}

	ps.SetQueue(nil, []*Track{a, x, b, x}, 0)
	if !ps.MoveUpcoming(nil, 3, 1, "x") {
		t.Fatalf("moving the second upcoming x should succeed")
	}
	if got := videoIds(ps.Queue); got != "a,x,x,b" {
		t.Fatalf("expected a,x,x,b after moving the second x, got %s", got)
	}
}

func videoIds(queue []*Track) string {
	ids := make([]string, len(queue))
	for i, item := range queue {
		ids[i] = item.VideoId
	}
	return strings.Join(ids, ",")
}
