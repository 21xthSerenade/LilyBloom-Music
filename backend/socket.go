package main

import (
	"fmt"
	"log"
	"net/http"
	"time"


	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/hub"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/party"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/protocol"
)

// WebSocket Handler

func handleWebSocket(w http.ResponseWriter, r *http.Request) {
	code := r.PathValue("code")
	token := parseSocketToken(r)
	if token == "" {
		http.Error(w, "missing token", http.StatusUnauthorized)
		return
	}

	p, err := store.Get(code)
	if err != nil {
		http.Error(w, "no such party", http.StatusNotFound)
		return
	}

	p.Lock()
	member, err := p.Authenticate(token)
	if err != nil {
		p.Unlock()
		http.Error(w, "bad token", http.StatusUnauthorized)
		return
	}
	p.Unlock()

	conn, err := upgrader.Upgrade(w, r, nil)
	if err != nil {
		log.Printf("WebSocket upgrade failed: %v", err)
		return
	}
	conn.SetReadLimit(config.WebSocketMaxBytes)
	_ = conn.SetReadDeadline(time.Now().Add(time.Duration(config.ConnectionIdleMs) * time.Millisecond))

	p.Lock()
	p.MarkConnected(member, true)
	p.Unlock()

	sc := hubInst.Attach(p.Code, member.MemberId, conn)

	// Send welcome frame
	p.Lock()
	welcome := map[string]interface{}{
		"type":     protocol.FrameWelcome,
		"you":      member.ToWire(),
		"party":    p.ToWire(),
		"serverMs": clock.NowMs(),
	}
	membersF := membersFrame(p)
	p.Unlock()

	_ = sc.WriteJSON(welcome)
	hubInst.Broadcast(p.Code, membersF, "")

	// Read loop
	defer func() {
		hubInst.Detach(p.Code, member.MemberId, sc)
		_ = sc.Close()

		p.Lock()
		p.MarkConnected(member, false)
		mFrame := membersFrame(p)
		p.Unlock()

		hubInst.Broadcast(p.Code, mFrame, "")
	}()

	for {
		var raw map[string]interface{}
		if err := conn.ReadJSON(&raw); err != nil {
			break
		}
		_ = conn.SetReadDeadline(time.Now().Add(time.Duration(config.ConnectionIdleMs) * time.Millisecond))
		handleSocketFrame(p, member, sc, raw)
	}
}

func handleSocketFrame(p *party.Party, member *party.Member, sc *hub.SafeConn, frame map[string]interface{}) {
	kind, _ := frame["type"].(string)
	if kind == "" {
		return
	}

	p.Lock()
	defer p.Unlock()
	if p.Members[member.MemberId] != member {
		return
	}
	if !p.SpendFrameBudget(member) {
		_ = sc.WriteJSON(map[string]interface{}{
			"type": protocol.FrameError, "error": "rate_limited", "message": "Too many messages at once.",
		})
		return
	}

	member.LastSeenMs = clock.NowMs()

	switch kind {
	case protocol.FramePing:
		_ = sc.WriteJSON(map[string]interface{}{
			"type":     protocol.FramePong,
			"clientMs": frame["clientMs"],
			"serverMs": clock.NowMs(),
		})

	case protocol.FrameSync:
		_ = sc.WriteJSON(stateFrame(p))

	case protocol.FrameSyncQueue:
		_ = sc.WriteJSON(queueFrame(p))

	case protocol.FrameReport:
		if posNum, ok := frame["positionMs"].(float64); ok && p.Playback.IsPlaying {
			drift := int64(posNum) - p.Playback.PositionAt(clock.NowMs())
			if drift > 1500 || drift < -1500 {
				log.Printf("party %s: %s drifted %dms", p.Code, member.DisplayName, drift)
			}
		}

	case protocol.FrameChatIn:
		handleChatFrame(p, member, sc, frame)

	case protocol.FrameControl:
		if !p.SpendControlBudget(member) {
			_ = sc.WriteJSON(map[string]interface{}{
				"type":    protocol.FrameError,
				"error":   "rate_limited",
				"message": "Too many controls at once.",
			})
			return
		}

		queueBefore := p.Playback.QueueSeq
		action, _ := frame["action"].(string)
		success, errCode, errMsg := applyControl(p, member, action, frame)
		if success {
			p.Touch()
			// If queue changed, broadcast queue first
			if p.Playback.QueueSeq != queueBefore {
				hubInst.Broadcast(p.Code, queueFrame(p), "")
			}
			hubInst.Broadcast(p.Code, stateFrame(p), "")
			if action == protocol.ActionKick ||
				action == protocol.ActionSetMaxMembers ||
				action == protocol.ActionSetHostOnlyControl ||
				action == protocol.ActionSetCoHost {
				hubInst.Broadcast(p.Code, membersFrame(p), "")
			}
			hubInst.Broadcast(p.Code, activityFrame(member, action, frame), "")
		} else if errCode != "" {
			_ = sc.WriteJSON(map[string]interface{}{
				"type":    protocol.FrameError,
				"error":   errCode,
				"message": errMsg,
			})
		}
	}
}

func handleChatFrame(p *party.Party, member *party.Member, sc *hub.SafeConn, frame map[string]interface{}) {
	action, _ := frame["action"].(string)
	sendError := func(err error) {
		if pe, ok := err.(*party.PartyError); ok {
			_ = sc.WriteJSON(map[string]interface{}{
				"type": protocol.FrameError, "error": pe.Code, "message": pe.Message,
			})
			return
		}
		_ = sc.WriteJSON(map[string]interface{}{
			"type": protocol.FrameError, "error": "chat_error", "message": err.Error(),
		})
	}
	broadcastPinned := func() {
		hubInst.Broadcast(p.Code, map[string]interface{}{
			"type": protocol.FrameChat, "action": protocol.ChatPinned,
			"pinnedMessageId": p.PinnedMessageId, "serverMs": clock.NowMs(),
		}, "")
	}
	broadcastMessage := func(message *party.ChatMessage) {
		hubInst.Broadcast(p.Code, map[string]interface{}{
			"type": protocol.FrameChat, "message": message, "serverMs": clock.NowMs(),
		}, "")
	}

	switch action {
	case protocol.ChatSend:
		clientId, _ := frame["clientId"].(string)
		text, _ := frame["text"].(string)
		image, _ := frame["image"].(string)
		var replyToId *string
		if reply, ok := frame["replyToId"].(string); ok && reply != "" {
			replyToId = &reply
		}
		message, err := p.SendChat(member, clientId, text, replyToId, image)
		if err != nil {
			sendError(err)
			return
		}
		broadcastMessage(message)
	case protocol.ChatDelete:
		messageId, _ := frame["messageId"].(string)
		message, err := p.DeleteChat(member, messageId)
		if err != nil {
			sendError(err)
			return
		}
		broadcastMessage(message)
		broadcastPinned()
	case protocol.ChatPin:
		messageId, _ := frame["messageId"].(string)
		pinned, ok := frame["pinned"].(bool)
		if !ok {
			sendError(party.NewPartyError(422, "invalid_pin", "Pin must be enabled or disabled."))
			return
		}
		if err := p.PinChat(member, messageId, pinned); err != nil {
			sendError(err)
			return
		}
		broadcastPinned()
	case protocol.ChatReact:
		messageId, _ := frame["messageId"].(string)
		emoji, _ := frame["emoji"].(string)
		message, err := p.ReactToChat(member, messageId, emoji)
		if err != nil {
			sendError(err)
			return
		}
		broadcastMessage(message)
	case protocol.ChatTyping:
		if member.ChatMuted {
			return
		}
		hubInst.Broadcast(p.Code, map[string]interface{}{
			"type":        protocol.FrameChat,
			"action":      protocol.ChatTyping,
			"memberId":    member.MemberId,
			"displayName": member.DisplayName,
			"expiresAtMs": clock.NowMs() + 4000,
			"serverMs":    clock.NowMs(),
		}, member.MemberId)
	case protocol.ChatMute:
		targetId, _ := frame["memberId"].(string)
		muted, ok := frame["muted"].(bool)
		if !ok {
			sendError(party.NewPartyError(422, "invalid_mute", "Chat mute must be enabled or disabled."))
			return
		}
		if err := p.SetChatMuted(member, targetId, muted); err != nil {
			sendError(err)
			return
		}
		hubInst.Broadcast(p.Code, membersFrame(p), "")
	default:
		sendError(party.NewPartyError(422, "unknown_chat_action", "Unknown chat action."))
	}
}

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

func stateFrame(p *party.Party) map[string]interface{} {
	return map[string]interface{}{
		"type":     protocol.FrameState,
		"playback": p.Playback.ToWire(clock.NowMs()),
		"serverMs": clock.NowMs(),
	}
}

func activityFrame(member *party.Member, action string, frame map[string]interface{}) map[string]interface{} {
	detail := action
	trackTitle := func(raw interface{}) string {
		track, _ := raw.(map[string]interface{})
		title, _ := track["title"].(string)
		return title
	}
	switch action {
	case protocol.ActionSetTrack:
		if title := trackTitle(frame["track"]); title != "" {
			detail = "Changed the song to \"" + title + "\""
		}
	case protocol.ActionQueueAdd:
		if tracks, ok := frame["tracks"].([]interface{}); ok && len(tracks) > 0 {
			title := trackTitle(tracks[0])
			if title != "" {
				if len(tracks) == 1 {
					detail = "Added \"" + title + "\" to the queue"
				} else {
					detail = fmt.Sprintf("Added \"%s\" and %d more to the queue", title, len(tracks)-1)
				}
			}
		}
	case protocol.ActionSetQueue:
		if tracks, ok := frame["queue"].([]interface{}); ok {
			detail = fmt.Sprintf("Replaced the queue with %d tracks", len(tracks))
		}
	case protocol.ActionQueueRemove:
		detail = "Removed a track from the queue"
	case protocol.ActionQueueClear:
		detail = "Cleared upcoming tracks"
	case protocol.ActionQueueMove:
		detail = "Reordered the upcoming queue"
	case protocol.ActionNext:
		detail = "Skipped to the next song"
	case protocol.ActionPrevious:
		detail = "Went back to the previous song"
	case protocol.ActionPlay:
		detail = "Started playback"
	case protocol.ActionPause:
		detail = "Paused playback"
	case protocol.ActionSeek:
		detail = "Changed the playback position"
	case protocol.ActionKick:
		detail = "Removed a listener from the party"
	case protocol.ActionSetMaxMembers:
		detail = "Kept the party unlimited"
	case protocol.ActionSetAutoplay:
		detail = "Changed AutoPlay"
	}
	return map[string]interface{}{"type": protocol.FrameActivity, "action": action, "by": member.DisplayName, "detail": detail, "atMs": clock.NowMs()}
}

func queueFrame(p *party.Party) map[string]interface{} {
	return map[string]interface{}{
		"type":     protocol.FrameQueue,
		"queue":    p.Playback.QueueToWire(),
		"serverMs": clock.NowMs(),
	}
}

func membersFrame(p *party.Party) map[string]interface{} {
	membersList := make([]map[string]interface{}, 0, len(p.Members))
	for _, m := range p.Members {
		membersList = append(membersList, m.ToWire())
	}
	return map[string]interface{}{
		"type":            protocol.FrameMembers,
		"members":         membersList,
		"maxMembers":      p.MaxMembers,
		"hostOnlyControl": p.HostOnlyControl,
		"serverMs":        clock.NowMs(),
	}
}

