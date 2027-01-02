package main

import (
	"log"
	"sync"
	"time"


	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
)

// Background Heartbeat Ticker

func startPresenceSweeper() {
	ticker := time.NewTicker(15 * time.Second)
	defer ticker.Stop()
	for range ticker.C {
		presenceTracker.Sweep(clock.NowMs())
	}
}

func startHeartbeatTicker() {
	interval := time.Duration(config.StateHeartbeatMs) * time.Millisecond
	if interval < 1*time.Second {
		interval = 1 * time.Second
	}
	runHeartbeatPasses(interval, 0, heartbeatPass)
}

func runHeartbeatPasses(interval time.Duration, limit int, pass func()) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()
	for {
		<-ticker.C
		pass()
		if limit > 0 {
			limit--
			if limit == 0 {
				return
			}
		}
	}
}

func heartbeatFanOut(codes []string, beat func(code string)) {
	var wg sync.WaitGroup
	for _, code := range codes {
		wg.Add(1)
		go func(c string) {
			defer wg.Done()
			defer func() {
				if r := recover(); r != nil {
					log.Printf("heartbeat for party %s panicked: %v", c, r)
				}
			}()
			beat(c)
		}(code)
	}
	wg.Wait()
}

func heartbeatPass() {
	now := clock.NowMs()
	codes := make([]string, 0, 8)
	frames := make(map[string]interface{}, 8)
	for _, p := range store.All() {
		if len(hubInst.MembersOnline(p.Code)) == 0 {
			continue
		}
		p.Lock()
		if len(p.Playback.SkipVotes) > 0 && p.Playback.SkipVoteEndsAtMs > 0 && now >= p.Playback.SkipVoteEndsAtMs {
			p.Playback.SkipVotes = nil
			p.Playback.SkipVoteEndsAtMs = 0
		}
		frames[p.Code] = stateFrame(p)
		p.Unlock()
		codes = append(codes, p.Code)
	}
	heartbeatFanOut(codes, func(code string) {
		hubInst.Broadcast(code, frames[code], "")
	})

	changed := store.Sweep(now)
	for _, p := range changed {
		p.Lock()
		mf := membersFrame(p)
		p.Unlock()
		hubInst.Broadcast(p.Code, mf, "")
	}

	activeCodes := hubInst.ActiveCodes()
	liveParties := store.All()
	liveMap := make(map[string]bool)
	for _, lp := range liveParties {
		liveMap[lp.Code] = true
	}
	for _, code := range activeCodes {
		if !liveMap[code] {
			hubInst.DropParty(code)
		}
	}
}
