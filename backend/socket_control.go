package main

import (
	"fmt"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/party"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/protocol"
)

func applyControl(p *party.Party, member *party.Member, action string, frame map[string]interface{}) (bool, string, string) {
	if protocol.ControlActions[action] && !p.MayControl(member) {
		return false, "host_only", "Only the host can control the music in this party."
	}

	var posPtr *int64
	if pos, ok := frame["positionMs"].(float64); ok {
		pVal := int64(pos)
		posPtr = &pVal
	}

	switch action {
	case protocol.ActionPlay:
		p.Playback.Play(&member.MemberId, posPtr)
		return true, "", ""

	case protocol.ActionPause:
		p.Playback.Pause(&member.MemberId, posPtr)
		return true, "", ""

	case protocol.ActionSeek:
		if posPtr == nil {
			return false, "missing_position", "seek requires positionMs"
		}
		p.Playback.Seek(&member.MemberId, *posPtr)
		return true, "", ""

	case protocol.ActionSetTrack:
		trackMap, _ := frame["track"].(map[string]interface{})
		t := party.TrackFromWire(trackMap)
		if t == nil {
			return false, "invalid_track", "Track must include videoId"
		}
		pos := int64(0)
		if posPtr != nil {
			pos = *posPtr
		}
		isPlaying := true
		if pVal, ok := frame["isPlaying"].(bool); ok {
			isPlaying = pVal
		}
		var qIndexPtr *int
		if qIndex, ok := frame["queueIndex"].(float64); ok {
			qi := int(qIndex)
			qIndexPtr = &qi
		}
		p.Playback.SetTrack(&member.MemberId, t, pos, isPlaying, qIndexPtr, &member.DisplayName)
		return true, "", ""

	case protocol.ActionSetQueue:
		itemsRaw, _ := frame["queue"].([]interface{})
		var tracks []*party.Track
		for _, item := range itemsRaw {
			if m, ok := item.(map[string]interface{}); ok {
				if tr := party.TrackFromWire(m); tr != nil {
					tracks = append(tracks, tr)
				}
			}
		}
		qIdx := -1
		if idxNum, ok := frame["queueIndex"].(float64); ok {
			qIdx = int(idxNum)
		}
		p.Playback.SetQueue(&member.MemberId, tracks, qIdx)
		return true, "", ""

	case protocol.ActionQueueAdd:
		var tracksToAdd []*party.Track
		if singleMap, ok := frame["track"].(map[string]interface{}); ok {
			if tr := party.TrackFromWire(singleMap); tr != nil {
				tracksToAdd = append(tracksToAdd, tr)
			}
		} else if itemsRaw, ok := frame["tracks"].([]interface{}); ok {
			for _, item := range itemsRaw {
				if m, ok := item.(map[string]interface{}); ok {
					if tr := party.TrackFromWire(m); tr != nil {
						tracksToAdd = append(tracksToAdd, tr)
					}
				}
			}
		}
		playNext, _ := frame["playNext"].(bool)
		for _, tr := range tracksToAdd {
			if tr.AddedBy == "" {
				tr.AddedBy = member.DisplayName
			}
		}
		ok, reason := p.Playback.AddUpcoming(&member.MemberId, tracksToAdd, playNext)
		if !ok {
			if reason == "queue_full" {
				return false, "queue_full", fmt.Sprintf("Queue is full (maximum %d upcoming songs).", config.MaxUpcomingQueue)
			}
			return false, reason, "Could not add track to queue."
		}
		return true, "", ""

	case protocol.ActionQueueRemove:
		vid, _ := frame["videoId"].(string)
		if vid == "" {
			if idxNum, ok := frame["index"].(float64); ok {
				idx := int(idxNum)
				if idx >= 0 && idx < len(p.Playback.Queue) {
					vid = p.Playback.Queue[idx].VideoId
				}
			}
		}
		if vid == "" {
			return false, "missing_track", "queueRemove requires videoId or index"
		}
		if !p.Playback.RemoveUpcoming(&member.MemberId, vid) {
			return false, "not_found", "Track is not in the upcoming queue"
		}
		return true, "", ""

	case protocol.ActionQueueClear:
		if !p.Playback.ClearUpcoming(&member.MemberId) {
			return false, "no_upcoming", "No upcoming tracks to clear"
		}
		return true, "", ""

	case protocol.ActionQueueMove:
		fromNum, okFrom := frame["fromIndex"].(float64)
		toNum, okTo := frame["toIndex"].(float64)
		if !okFrom || !okTo {
			return false, "missing_indices", "queueMove requires fromIndex and toIndex"
		}
		var videoId string
		if v, ok := frame["videoId"].(string); ok {
			videoId = v
		}
		if !p.Playback.MoveUpcoming(&member.MemberId, int(fromNum), int(toNum), videoId) {
			return false, "invalid_move", "Invalid queue move indices"
		}
		return true, "", ""

	case protocol.ActionShuffleQueue:
		p.Playback.ShuffleEnabled = !p.Playback.ShuffleEnabled
		if !p.Playback.ShuffleEnabled {
			p.Playback.Touch(&member.MemberId)
			return true, "", ""
		}
		start := p.Playback.QueueIndex + 1
		if start < 0 {
			start = 0
		}
		for i := len(p.Playback.Queue) - 1; i > start; i-- {
			j := start + int(clock.NowMs())%(i-start+1)
			if j < start {
				j = start
			}
			p.Playback.Queue[i], p.Playback.Queue[j] = p.Playback.Queue[j], p.Playback.Queue[i]
		}
		p.Playback.TouchQueue(&member.MemberId)
		p.Playback.Touch(&member.MemberId)
		return true, "", ""

	case protocol.ActionSetRepeat:
		mode, _ := frame["mode"].(string)
		if mode != "off" && mode != "one" && mode != "all" {
			return false, "invalid_repeat", "Repeat mode must be off, one, or all."
		}
		p.Playback.RepeatMode = mode
		p.Playback.Touch(&member.MemberId)
		return true, "", ""

	case protocol.ActionVoteSkip:
		if p.Playback.Track == nil {
			return false, "no_track", "Nothing is playing."
		}
		if videoId, _ := frame["videoId"].(string); videoId != p.Playback.Track.VideoId {
			return true, "", ""
		}
		if p.Playback.SkipVoteEndsAtMs <= clock.NowMs() {
			p.Playback.SkipVotes = nil
			p.Playback.SkipVoteEndsAtMs = clock.NowMs() + 30000
		}
		found := false
		for _, id := range p.Playback.SkipVotes {
			if id == member.MemberId {
				found = true
			}
		}
		if !found {
			p.Playback.SkipVotes = append(p.Playback.SkipVotes, member.MemberId)
		}
		connected := 0
		for _, mem := range p.Members {
			if mem.Connected {
				connected++
			}
		}
		if connected < 1 {
			connected = 1
		}
		if len(p.Playback.SkipVotes) >= connected/2+1 {
			p.Playback.SkipVotes = nil
			p.Playback.SkipVoteEndsAtMs = 0
			p.Playback.Step(&member.MemberId, 1, &member.DisplayName)
		}
		return true, "", ""

	case protocol.ActionNext:
		if !p.Playback.Step(&member.MemberId, 1, &member.DisplayName) {
			return false, "end_of_queue", "Already at the end of the queue."
		}
		return true, "", ""

	case protocol.ActionPrevious:
		if !p.Playback.Step(&member.MemberId, -1, &member.DisplayName) {
			return false, "start_of_queue", "Already at the beginning of the queue."
		}
		return true, "", ""

	case protocol.ActionSetMaxMembers:
		value, _ := frame["maxMembers"].(float64)
		if err := p.SetMaxMembers(member, int(value)); err != nil {
			pe := err.(*party.PartyError)
			return false, pe.Code, pe.Message
		}
		return true, "", ""

	case protocol.ActionSetAutoplay:
		enabled, ok := frame["enabled"].(bool)
		if !ok {
			return false, "invalid_autoplay", "AutoPlay must be enabled or disabled."
		}
		p.Playback.SetAutoplay(&member.MemberId, enabled)
		return true, "", ""

	case protocol.ActionSetHostOnlyControl:
		enabled, ok := frame["enabled"].(bool)
		if !ok {
			return false, "invalid_control_policy", "Host-only control must be enabled or disabled."
		}
		if err := p.SetHostOnlyControl(member, enabled); err != nil {
			pe := err.(*party.PartyError)
			return false, pe.Code, pe.Message
		}
		return true, "", ""

	case protocol.ActionSetCoHost:
		targetID, _ := frame["memberId"].(string)
		enabled, _ := frame["enabled"].(bool)
		if _, present := frame["enabled"]; !present {
			enabled = true
		}
		if err := p.SetCoHost(member, targetID, enabled); err != nil {
			pe := err.(*party.PartyError)
			return false, pe.Code, pe.Message
		}
		return true, "", ""

	case protocol.ActionKick:
		targetID, _ := frame["memberId"].(string)
		if !member.IsHost && !member.IsCoHost {
			return false, "host_only", "Only the host or co-host can remove listeners."
		}
		if target := p.Members[targetID]; targetID == "" || targetID == member.MemberId || (target != nil && target.IsHost) {
			return false, "invalid_member", "Choose another listener to remove."
		}
		if p.Remove(targetID) == nil {
			return false, "not_found", "That listener is no longer in this party."
		}
		hubInst.Send(p.Code, targetID, map[string]interface{}{
			"type":    protocol.FrameBye,
			"reason":  "kicked",
			"message": "The host removed you from this party.",
		})
		hubInst.CloseMember(p.Code, targetID)
		return true, "", ""

	default:
		return false, "unknown_action", fmt.Sprintf("Unknown control action '%s'", action)
	}
}

// Frame builders
