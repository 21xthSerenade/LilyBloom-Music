package party

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"sort"
	"strings"
	"sync"
	"unicode/utf8"

	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/codes"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
)

type PartyError struct {
	Status  int    `json:"status"`
	Code    string `json:"error"`
	Message string `json:"message"`
}

func (e *PartyError) Error() string {
	return e.Message
}

func NewPartyError(status int, code, message string) *PartyError {
	return &PartyError{Status: status, Code: code, Message: message}
}

type Track struct {
	VideoId      string  `json:"videoId"`
	Title        string  `json:"title"`
	Artist       string  `json:"artist"`
	ThumbnailUrl *string `json:"thumbnailUrl,omitempty"`
	DurationMs   *int64  `json:"durationMs,omitempty"`
	FromAutoplay bool    `json:"fromAutoplay"`
	AddedBy      string  `json:"addedBy,omitempty"`
}

func TrackFromWire(raw map[string]interface{}) *Track {
	if raw == nil {
		return nil
	}
	vid, _ := raw["videoId"].(string)
	if vid == "" {
		return nil
	}
	if len(vid) > 128 {
		vid = vid[:128]
	}

	title, _ := raw["title"].(string)
	if len(title) > 300 {
		title = title[:300]
	}

	artist, _ := raw["artist"].(string)
	if len(artist) > 300 {
		artist = artist[:300]
	}

	var thumbPtr *string
	if t, ok := raw["thumbnailUrl"].(string); ok && t != "" {
		if len(t) > 1000 {
			t = t[:1000]
		}
		thumbPtr = &t
	}

	var durPtr *int64
	if d, ok := raw["durationMs"].(float64); ok && d > 0 {
		dur := int64(d)
		durPtr = &dur
	}

	fromAutoplay, _ := raw["fromAutoplay"].(bool)

	return &Track{
		VideoId:      vid,
		Title:        title,
		Artist:       artist,
		ThumbnailUrl: thumbPtr,
		DurationMs:   durPtr,
		FromAutoplay: fromAutoplay,
	}
}

type PlaybackState struct {
	Track           *Track   `json:"track"`
	Queue           []*Track `json:"-"`
	QueueIndex      int      `json:"queueIndex"`
	IsPlaying       bool     `json:"isPlaying"`
	PositionMs      int64    `json:"positionMs"`
	AnchorMs        int64    `json:"anchorMs"`
	Seq             int      `json:"seq"`
	QueueSeq        int      `json:"queueSeq"`
	UpdatedBy       *string  `json:"updatedBy"`
	UpdatedAtMs     int64    `json:"updatedAtMs"`
	StartedBy       *string  `json:"startedBy"`
	StartedByName   *string  `json:"startedByName"`
	AutoplayEnabled bool     `json:"autoplayEnabled"`
	RepeatMode      string   `json:"repeatMode"`
	SkipVotes       []string `json:"-"`
	SkipVoteEndsAtMs int64 `json:"-"`
	ShuffleEnabled  bool     `json:"shuffleEnabled"`
}

func NewPlaybackState() *PlaybackState {
	now := clock.NowMs()
	return &PlaybackState{
		Queue:       make([]*Track, 0),
		QueueIndex:  -1,
		AnchorMs:    now,
		UpdatedAtMs: now,
	}
}

func (p *PlaybackState) PositionAt(serverMs int64) int64 {
	if !p.IsPlaying {
		return p.PositionMs
	}
	elapsed := serverMs - p.AnchorMs
	if elapsed < 0 {
		elapsed = 0
	}
	pos := p.PositionMs + elapsed
	if p.Track != nil && p.Track.DurationMs != nil && *p.Track.DurationMs > 0 {
		if pos > *p.Track.DurationMs {
			return *p.Track.DurationMs
		}
	}
	return pos
}

func (p *PlaybackState) Touch(memberId *string) {
	p.Seq++
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) TouchQueue(memberId *string) {
	p.QueueSeq++
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) Play(memberId *string, positionMs *int64) {
	now := clock.NowMs()
	startAt := p.PositionAt(now)
	if positionMs != nil {
		startAt = *positionMs
	}
	if startAt < 0 {
		startAt = 0
	}
	p.PositionMs = startAt
	p.IsPlaying = true
	p.AnchorMs = now + int64(config.PlayLeadMs)
	p.Touch(memberId)
}

func (p *PlaybackState) Pause(memberId *string, positionMs *int64) {
	now := clock.NowMs()
	pauseAt := p.PositionAt(now)
	if positionMs != nil {
		pauseAt = *positionMs
	}
	if pauseAt < 0 {
		pauseAt = 0
	}
	p.PositionMs = pauseAt
	p.IsPlaying = false
	p.AnchorMs = now
	p.Touch(memberId)
}

func (p *PlaybackState) Seek(memberId *string, positionMs int64) {
	if positionMs < 0 {
		positionMs = 0
	}
	p.PositionMs = positionMs
	lead := int64(0)
	if p.IsPlaying {
		lead = int64(config.PlayLeadMs)
	}
	p.AnchorMs = clock.NowMs() + lead
	p.Touch(memberId)
}

func (p *PlaybackState) SetTrack(
	memberId *string,
	track *Track,
	positionMs int64,
	isPlaying bool,
	queueIndex *int,
	memberName *string,
) {
	p.SkipVotes = nil
	p.SkipVoteEndsAtMs = 0
	if track != nil && !(queueIndex != nil && *queueIndex >= 0 && *queueIndex < len(p.Queue) && p.Queue[*queueIndex].VideoId == track.VideoId) {
		if nearestIndexOf(p.Queue, track.VideoId, p.QueueIndex) == -1 {
			insertAt := p.QueueIndex + 1
			if insertAt < 0 {
				insertAt = 0
			}
			if insertAt > len(p.Queue) {
				insertAt = len(p.Queue)
			}
			queued := *track
			if queued.AddedBy == "" && memberName != nil {
				queued.AddedBy = *memberName
			}
			p.Queue = append(p.Queue, nil)
			copy(p.Queue[insertAt+1:], p.Queue[insertAt:])
			p.Queue[insertAt] = &queued
			idx := insertAt
			queueIndex = &idx
			p.TouchQueue(memberId)
		}
	}
	p.Track = track
	if positionMs < 0 {
		positionMs = 0
	}
	p.PositionMs = positionMs
	p.IsPlaying = isPlaying && track != nil
	lead := int64(0)
	if p.IsPlaying {
		lead = int64(config.PlayLeadMs)
	}
	p.AnchorMs = clock.NowMs() + lead

	if queueIndex != nil && *queueIndex >= 0 && *queueIndex < len(p.Queue) &&
		track != nil && p.Queue[*queueIndex].VideoId == track.VideoId {
		p.QueueIndex = *queueIndex
	} else if track != nil {
		p.QueueIndex = nearestIndexOf(p.Queue, track.VideoId, p.QueueIndex)
	} else if queueIndex != nil {
		p.QueueIndex = *queueIndex
	}

	p.StartedBy = memberId
	p.StartedByName = memberName
	p.Touch(memberId)
}

func (p *PlaybackState) SetQueue(memberId *string, queue []*Track, queueIndex int) {
	knownAddedBy := map[string]string{}
	for _, t := range p.Queue {
		if t.AddedBy != "" {
			knownAddedBy[t.VideoId] = t.AddedBy
		}
	}
	for _, t := range queue {
		if t.AddedBy == "" {
			t.AddedBy = knownAddedBy[t.VideoId]
		}
	}
	if p.Track != nil {
		if queueIndex < 0 || queueIndex >= len(queue) || queue[queueIndex].VideoId != p.Track.VideoId {
			queueIndex = nearestIndexOf(queue, p.Track.VideoId, queueIndex)
		}
	}

	if queueIndex >= 0 && queueIndex < len(queue) {
		pastAndCurrent := queue[:queueIndex+1]
		endUpcoming := queueIndex + 1 + config.MaxUpcomingQueue
		if endUpcoming > len(queue) {
			endUpcoming = len(queue)
		}
		upcoming := queue[queueIndex+1 : endUpcoming]
		newQ := make([]*Track, 0, len(pastAndCurrent)+len(upcoming))
		newQ = append(newQ, pastAndCurrent...)
		newQ = append(newQ, upcoming...)
		p.Queue = newQ
		p.QueueIndex = queueIndex
	} else {
		maxLen := config.MaxQueueLength
		if len(queue) < maxLen {
			maxLen = len(queue)
		}
		p.Queue = queue[:maxLen]
		if queueIndex >= 0 && queueIndex < len(p.Queue) {
			p.QueueIndex = queueIndex
		} else {
			p.QueueIndex = -1
		}
	}
	p.TouchQueue(memberId)
}

func nearestIndexOf(queue []*Track, videoId string, around int) int {
	if around+1 >= 0 && around+1 < len(queue) && queue[around+1].VideoId == videoId {
		return around + 1
	}
	if around-1 >= 0 && around-1 < len(queue) && queue[around-1].VideoId == videoId {
		return around - 1
	}
	best := -1
	bestDistance := 0
	for i, item := range queue {
		if item.VideoId != videoId {
			continue
		}
		distance := i - around
		if distance < 0 {
			distance = -distance*2 + 1
		}
		if best == -1 || distance < bestDistance {
			best = i
			bestDistance = distance
		}
	}
	return best
}

func withoutQueuedAutoplay(queue []*Track, queueIndex int, tracks []*Track) []*Track {
	waiting := make(map[string]bool)
	for i := queueIndex + 1; i < len(queue); i++ {
		if i >= 0 {
			waiting[queue[i].VideoId] = true
		}
	}
	out := make([]*Track, 0, len(tracks))
	for _, t := range tracks {
		if t == nil {
			continue
		}
		if t.FromAutoplay {
			if waiting[t.VideoId] {
				continue
			}
			waiting[t.VideoId] = true
		}
		out = append(out, t)
	}
	return out
}

func (p *PlaybackState) AddUpcoming(memberId *string, tracks []*Track, playNext bool) (bool, string) {
	currentUpcoming := 0
	if p.QueueIndex >= 0 {
		currentUpcoming = len(p.Queue) - 1 - p.QueueIndex
		if currentUpcoming < 0 {
			currentUpcoming = 0
		}
	} else {
		currentUpcoming = len(p.Queue)
	}

	slotsLeft := config.MaxUpcomingQueue - currentUpcoming
	if slotsLeft <= 0 {
		return false, "queue_full"
	}

	toAdd := withoutQueuedAutoplay(p.Queue, p.QueueIndex, tracks)
	if len(toAdd) == 0 && len(tracks) > 0 {
		return true, ""
	}
	if len(toAdd) > slotsLeft {
		toAdd = toAdd[:slotsLeft]
	}
	if len(toAdd) == 0 {
		return false, "no_tracks"
	}

	if playNext && p.QueueIndex >= 0 && p.QueueIndex < len(p.Queue) {
		insertAt := p.QueueIndex + 1
		newQ := make([]*Track, 0, len(p.Queue)+len(toAdd))
		newQ = append(newQ, p.Queue[:insertAt]...)
		newQ = append(newQ, toAdd...)
		newQ = append(newQ, p.Queue[insertAt:]...)
		p.Queue = newQ
	} else {
		p.Queue = append(p.Queue, toAdd...)
	}

	p.TouchQueue(memberId)
	return true, ""
}

func (p *PlaybackState) upcomingIndexOf(videoId string) int {
	for i := p.QueueIndex + 1; i < len(p.Queue); i++ {
		if i >= 0 && p.Queue[i].VideoId == videoId {
			return i
		}
	}
	return -1
}

func (p *PlaybackState) RemoveUpcoming(memberId *string, videoId string) bool {
	match := -1
	for i, track := range p.Queue {
		if i != p.QueueIndex && track.VideoId == videoId {
			match = i
			break
		}
	}
	if match == -1 {
		return false
	}

	p.Queue = append(p.Queue[:match], p.Queue[match+1:]...)
	if p.QueueIndex > match {
		p.QueueIndex--
	}
	p.TouchQueue(memberId)
	return true
}

func (p *PlaybackState) ClearUpcoming(memberId *string) bool {
	if p.QueueIndex >= 0 {
		if len(p.Queue) <= p.QueueIndex+1 {
			return false
		}
		p.Queue = p.Queue[:p.QueueIndex+1]
	} else {
		if len(p.Queue) == 0 {
			return false
		}
		p.Queue = p.Queue[:0]
	}
	p.TouchQueue(memberId)
	return true
}

func (p *PlaybackState) MoveUpcoming(memberId *string, fromIdx, toIdx int, videoId string) bool {
	if videoId != "" && !(fromIdx >= 0 && fromIdx < len(p.Queue) && p.Queue[fromIdx].VideoId == videoId) {
		match := -1
		for i, track := range p.Queue {
			if i != p.QueueIndex && track.VideoId == videoId {
				match = i
				break
			}
		}
		if match == -1 {
			return false
		}
		fromIdx = match
	}

	if fromIdx < 0 || fromIdx >= len(p.Queue) || toIdx < 0 || toIdx >= len(p.Queue) {
		return false
	}
	if fromIdx == p.QueueIndex {
		return false
	}
	if fromIdx == toIdx {
		return true
	}

	var current *Track
	if p.QueueIndex >= 0 && p.QueueIndex < len(p.Queue) {
		current = p.Queue[p.QueueIndex]
	}
	item := p.Queue[fromIdx]
	p.Queue = append(p.Queue[:fromIdx], p.Queue[fromIdx+1:]...)
	// Insert at toIdx
	newQ := make([]*Track, 0, len(p.Queue)+1)
	newQ = append(newQ, p.Queue[:toIdx]...)
	newQ = append(newQ, item)
	newQ = append(newQ, p.Queue[toIdx:]...)
	p.Queue = newQ
	if current != nil {
		for i, track := range p.Queue {
			if track == current {
				p.QueueIndex = i
				break
			}
		}
	}

	p.TouchQueue(memberId)
	return true
}

func (p *PlaybackState) Step(memberId *string, delta int, memberName *string) bool {
	target := p.QueueIndex + delta
	if delta > 0 && p.RepeatMode == "one" && p.Track != nil {
		target = p.QueueIndex
	} else if target >= len(p.Queue) && p.RepeatMode == "all" && len(p.Queue) > 0 {
		target = 0
	} else if target < 0 && p.RepeatMode == "all" && len(p.Queue) > 0 {
		target = len(p.Queue) - 1
	}
	if target < 0 || target >= len(p.Queue) {
		return false
	}
	p.SkipVotes = nil
	p.SkipVoteEndsAtMs = 0
	p.SetTrack(memberId, p.Queue[target], 0, true, &target, memberName)
	return true
}

func (p *PlaybackState) ToWire(serverMs int64) map[string]interface{} {
	var trackWire interface{}
	if p.Track != nil {
		trackWire = p.Track
	}

	return map[string]interface{}{
		"seq":                 p.Seq,
		"track":               trackWire,
		"queueSeq":            p.QueueSeq,
		"queueIndex":          p.QueueIndex,
		"queueLength":         len(p.Queue),
		"isPlaying":           p.IsPlaying,
		"positionMs":          p.PositionMs,
		"anchorMs":            p.AnchorMs,
		"effectivePositionMs": p.PositionAt(serverMs),
		"updatedBy":           p.UpdatedBy,
		"startedBy":           p.StartedBy,
		"startedByName":       p.StartedByName,
		"autoplayEnabled":     p.AutoplayEnabled,
		"repeatMode":          p.RepeatMode,
		"skipVotes":           len(p.SkipVotes),
		"skipVoters":          p.SkipVotes,
		"skipVoteEndsAtMs":    p.SkipVoteEndsAtMs,
		"shuffleEnabled":      p.ShuffleEnabled,
		"updatedAtMs":         p.UpdatedAtMs,
	}
}

func (p *PlaybackState) SetAutoplay(memberId *string, enabled bool) {
	if p.AutoplayEnabled == enabled {
		return
	}
	p.AutoplayEnabled = enabled
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) QueueToWire() map[string]interface{} {
	return map[string]interface{}{
		"seq":   p.QueueSeq,
		"index": p.QueueIndex,
		"items": p.Queue,
	}
}

type Member struct {
	MemberId          string  `json:"memberId"`
	UserId            string  `json:"userId"`
	DeviceId          string  `json:"-"`
	DisplayName       string  `json:"displayName"`
	AvatarUrl         *string `json:"avatarUrl,omitempty"`
	Token             string  `json:"-"`
	IsHost            bool    `json:"isHost"`
	IsCoHost          bool    `json:"isCoHost"`
	Connected         bool    `json:"connected"`
	JoinedAtMs        int64   `json:"joinedAtMs"`
	LastSeenMs        int64   `json:"lastSeenMs"`
	ControlBudget     float64 `json:"-"`
	ControlBudgetAtMs int64   `json:"-"`
	FrameBudget       float64 `json:"-"`
	FrameBudgetAtMs   int64   `json:"-"`
	ChatMuted         bool    `json:"chatMuted"`
	ChatBudget        float64 `json:"-"`
	ChatBudgetAtMs    int64   `json:"-"`
}

func (m *Member) ToWire() map[string]interface{} {
	return map[string]interface{}{
		"memberId":    m.MemberId,
		"userId":      m.UserId,
		"displayName": m.DisplayName,
		"avatarUrl":   m.AvatarUrl,
		"isHost":      m.IsHost,
		"isCoHost":    m.IsCoHost,
		"connected":   m.Connected,
		"joinedAtMs":  m.JoinedAtMs,
		"lastSeenMs":  m.LastSeenMs,
		"chatMuted":   m.ChatMuted,
	}
}

type ChatMessage struct {
	Id          string              `json:"id"`
	ClientId    string              `json:"clientId"`
	MemberId    string              `json:"memberId"`
	DisplayName string              `json:"displayName"`
	AvatarUrl   *string             `json:"avatarUrl,omitempty"`
	Text        string              `json:"text"`
	Image       string              `json:"image,omitempty"`
	AtMs        int64               `json:"atMs"`
	ReplyToId   *string             `json:"replyToId,omitempty"`
	Deleted     bool                `json:"deleted"`
	Reactions   map[string][]string `json:"reactions"`
}

func (m *ChatMessage) clone() *ChatMessage {
	if m == nil {
		return nil
	}
	out := *m
	if m.AvatarUrl != nil {
		avatar := *m.AvatarUrl
		out.AvatarUrl = &avatar
	}
	if m.ReplyToId != nil {
		reply := *m.ReplyToId
		out.ReplyToId = &reply
	}
	out.Reactions = make(map[string][]string, len(m.Reactions))
	for emoji, members := range m.Reactions {
		out.Reactions[emoji] = append([]string(nil), members...)
	}
	return &out
}

type Party struct {
	mu              sync.Mutex
	Code            string
	Members         map[string]*Member
	Playback        *PlaybackState
	MaxMembers      int
	HostOnlyControl bool
	ChatMessages    []*ChatMessage
	PinnedMessageId string
	CreatedAtMs     int64
	TouchedAtMs     int64
	EmptySinceMs    *int64
}

func NewParty(code string) *Party {
	return NewPartyWithMaxMembers(code, 0)
}

// NewPartyWithMaxMembers keeps the old constructor shape for compatibility.
// The value is ignored: zero on the wire means the room is unlimited.
func NewPartyWithMaxMembers(code string, maxMembers int) *Party {
	now := clock.NowMs()
	empty := now
	return &Party{
		Code:         code,
		Members:      make(map[string]*Member),
		Playback:     NewPlaybackState(),
		MaxMembers:   0,
		ChatMessages: make([]*ChatMessage, 0),
		CreatedAtMs:  now,
		TouchedAtMs:  now,
		EmptySinceMs: &empty,
	}
}

func (p *Party) Lock()   { p.mu.Lock() }
func (p *Party) Unlock() { p.mu.Unlock() }

func (p *Party) Touch() {
	p.TouchedAtMs = clock.NowMs()
}

func (p *Party) Host() *Member {
	for _, m := range p.Members {
		if m.IsHost {
			return m
		}
	}
	return nil
}

func (p *Party) Join(userId, deviceId, displayName string, avatarUrl *string, rejoinToken string) (*Member, error) {
	now := clock.NowMs()
	// Rejoining device check
	for _, m := range p.Members {
		if m.DeviceId == deviceId {
			if subtle.ConstantTimeCompare([]byte(m.Token), []byte(rejoinToken)) != 1 {
				return nil, NewPartyError(401, "rejoin_denied", "This device is already in that party. Rejoin from the app it was joined from.")
			}
			m.DisplayName = displayName
			m.AvatarUrl = avatarUrl
			m.UserId = userId
			m.LastSeenMs = now
			p.Touch()
			return m, nil
		}
	}

	m := &Member{
		MemberId:          randomHex(8),
		UserId:            userId,
		DeviceId:          deviceId,
		DisplayName:       displayName,
		AvatarUrl:         avatarUrl,
		Token:             randomToken(24),
		IsHost:            len(p.Members) == 0,
		Connected:         false,
		JoinedAtMs:        now,
		LastSeenMs:        now,
		ControlBudget:     config.ControlRatePerSecond,
		ControlBudgetAtMs: now,
		FrameBudget:       config.FrameRatePerSecond,
		FrameBudgetAtMs:   now,
		ChatBudget:        config.ChatRatePerSecond,
		ChatBudgetAtMs:    now,
	}
	p.Members[m.MemberId] = m
	p.Touch()
	return m, nil
}

// SetMaxMembers is retained for older clients. It can no longer restore a
// member limit; every room stays unlimited and reports zero.
func (p *Party) SetMaxMembers(member *Member, maxMembers int) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host can change the party size.")
	}
	p.MaxMembers = 0
	p.Touch()
	return nil
}

func (p *Party) SpendChatBudget(member *Member) bool {
	now := clock.NowMs()
	elapsedS := float64(now-member.ChatBudgetAtMs) / 1000.0
	if elapsedS < 0 {
		elapsedS = 0
	}
	member.ChatBudget += elapsedS * config.ChatRatePerSecond
	if member.ChatBudget > config.ChatRatePerSecond {
		member.ChatBudget = config.ChatRatePerSecond
	}
	member.ChatBudgetAtMs = now
	if member.ChatBudget < 1.0 {
		return false
	}
	member.ChatBudget -= 1.0
	return true
}

func (p *Party) SendChat(member *Member, clientId, text string, replyToId *string, image string) (*ChatMessage, error) {
	if member.ChatMuted {
		return nil, NewPartyError(403, "chat_muted", "You are muted in this room.")
	}
	clientId = strings.TrimSpace(clientId)
	if len(clientId) > 128 {
		return nil, NewPartyError(422, "invalid_chat", "Chat clientId is too long.")
	}
	if clientId != "" {
		for _, existing := range p.ChatMessages {
			if existing.MemberId == member.MemberId && existing.ClientId == clientId {
				return existing.clone(), nil
			}
		}
	}
	text = strings.TrimSpace(text)
	if image != "" && (!strings.HasPrefix(image, "data:image/jpeg;base64,") || len(image) > 1000000) {
		return nil, NewPartyError(422, "invalid_chat_image", "Chat images must be a JPEG under 300 KB.")
	}
	if (text == "" && image == "") || utf8.RuneCountInString(text) > 1000 {
		return nil, NewPartyError(422, "invalid_chat", "Chat messages must be between 1 and 1000 characters.")
	}
	if replyToId != nil {
		reply := strings.TrimSpace(*replyToId)
		if reply == "" {
			replyToId = nil
		} else {
			found := false
			for _, existing := range p.ChatMessages {
				if existing.Id == reply {
					found = true
					break
				}
			}
			if !found {
				return nil, NewPartyError(404, "chat_not_found", "The message being replied to is no longer in this room.")
			}
			replyToId = &reply
		}
	}
	if !p.SpendChatBudget(member) {
		return nil, NewPartyError(429, "chat_rate_limited", "Too many chat messages at once.")
	}
	message := &ChatMessage{
		Id:          randomHex(12),
		ClientId:    clientId,
		MemberId:    member.MemberId,
		DisplayName: member.DisplayName,
		AvatarUrl:   member.AvatarUrl,
		Text:        text,
		Image:       image,
		AtMs:        clock.NowMs(),
		ReplyToId:   replyToId,
		Reactions:   make(map[string][]string),
	}
	p.ChatMessages = append(p.ChatMessages, message)
	if limit := config.ChatHistoryLimit; limit > 0 && len(p.ChatMessages) > limit {
		p.ChatMessages = append([]*ChatMessage(nil), p.ChatMessages[len(p.ChatMessages)-limit:]...)
		pinnedKept := false
		for _, kept := range p.ChatMessages {
			if kept.Id == p.PinnedMessageId {
				pinnedKept = true
			}
		}
		if !pinnedKept {
			p.PinnedMessageId = ""
		}
	}
	p.Touch()
	return message.clone(), nil
}

func (p *Party) DeleteChat(member *Member, messageId string) (*ChatMessage, error) {
	for _, message := range p.ChatMessages {
		if message.Id != messageId {
			continue
		}
		if message.MemberId != member.MemberId && !member.IsHost && !member.IsCoHost {
			return nil, NewPartyError(403, "chat_delete_forbidden", "Only the sender or host can delete this message.")
		}
		message.Deleted = true
		message.Text = ""
		message.Reactions = make(map[string][]string)
		if p.PinnedMessageId == message.Id {
			p.PinnedMessageId = ""
		}
		p.Touch()
		return message.clone(), nil
	}
	return nil, NewPartyError(404, "chat_not_found", "That message is no longer in this room.")
}

func (p *Party) ReactToChat(member *Member, messageId, emoji string) (*ChatMessage, error) {
	if emoji == "" || len([]rune(emoji)) > 8 {
		return nil, NewPartyError(422, "invalid_reaction", "That reaction is not available.")
	}
	for _, r := range emoji {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') {
			return nil, NewPartyError(422, "invalid_reaction", "That reaction is not available.")
		}
	}
	for _, message := range p.ChatMessages {
		if message.Id != messageId {
			continue
		}
		if message.Deleted {
			return nil, NewPartyError(409, "chat_deleted", "That message was deleted.")
		}
		// One reaction per member per message: another emoji moves it,
		// the same emoji again removes it.
		hadSame := false
		for _, id := range message.Reactions[emoji] {
			if id == member.MemberId {
				hadSame = true
			}
		}
		for key, members := range message.Reactions {
			next := members[:0]
			for _, id := range members {
				if id != member.MemberId {
					next = append(next, id)
				}
			}
			if len(next) == 0 {
				delete(message.Reactions, key)
			} else {
				message.Reactions[key] = next
			}
		}
		if !hadSame {
			message.Reactions[emoji] = append(message.Reactions[emoji], member.MemberId)
		}
		p.Touch()
		return message.clone(), nil
	}
	return nil, NewPartyError(404, "chat_not_found", "That message is no longer in this room.")
}

func (p *Party) PinChat(member *Member, messageId string, pinned bool) error {
	if !member.IsHost && !member.IsCoHost {
		return NewPartyError(403, "host_only", "Only the host or co-host can pin messages.")
	}
	if !pinned {
		if p.PinnedMessageId == messageId {
			p.PinnedMessageId = ""
		}
		p.Touch()
		return nil
	}
	for _, message := range p.ChatMessages {
		if message.Id != messageId {
			continue
		}
		if message.Deleted {
			return NewPartyError(409, "chat_deleted", "That message was deleted.")
		}
		p.PinnedMessageId = messageId
		p.Touch()
		return nil
	}
	return NewPartyError(404, "chat_not_found", "That message is no longer in this room.")
}

func (p *Party) SetChatMuted(member *Member, targetId string, muted bool) error {
	if !member.IsHost && !member.IsCoHost {
		return NewPartyError(403, "host_only", "Only the host or co-host can mute chat members.")
	}
	target := p.Members[targetId]
	if target == nil {
		return NewPartyError(404, "not_found", "That listener is no longer in this party.")
	}
	if target.IsHost || target.MemberId == member.MemberId {
		return NewPartyError(409, "invalid_member", "That member cannot be muted in chat.")
	}
	target.ChatMuted = muted
	p.Touch()
	return nil
}

func (p *Party) ChatHistory() []*ChatMessage {
	out := make([]*ChatMessage, 0, len(p.ChatMessages))
	for _, message := range p.ChatMessages {
		out = append(out, message.clone())
	}
	return out
}

func (p *Party) SetHostOnlyControl(member *Member, enabled bool) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host can change who controls the music.")
	}
	if p.HostOnlyControl == enabled {
		return nil
	}
	p.HostOnlyControl = enabled
	p.Touch()
	return nil
}

// SetCoHost appoints the room's single co-host, replacing any previous one.
func (p *Party) SetCoHost(member *Member, targetId string, enabled bool) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host can choose the co-host.")
	}
	target := p.Members[targetId]
	if target == nil || target.IsHost {
		return NewPartyError(409, "invalid_member", "Choose another listener as co-host.")
	}
	for _, m := range p.Members {
		m.IsCoHost = false
	}
	target.IsCoHost = enabled
	p.Touch()
	return nil
}

func (p *Party) MayControl(member *Member) bool {
	return !p.HostOnlyControl || member.IsHost || member.IsCoHost
}

func (p *Party) Authenticate(token string) (*Member, error) {
	for _, m := range p.Members {
		if subtle.ConstantTimeCompare([]byte(m.Token), []byte(token)) == 1 {
			return m, nil
		}
	}
	return nil, NewPartyError(401, "bad_token", "This device is not a member of that party.")
}

func (p *Party) Remove(memberId string) *Member {
	m, ok := p.Members[memberId]
	if !ok {
		return nil
	}
	delete(p.Members, memberId)
	if m.IsHost && len(p.Members) > 0 {
		var next *Member
		for _, candidate := range p.Members {
			if candidate.IsCoHost {
				next = candidate
				break
			}
			if next == nil || candidate.JoinedAtMs < next.JoinedAtMs {
				next = candidate
			}
		}
		next.IsHost = true
		next.IsCoHost = false
	}
	p.Touch()
	p.refreshEmptiness()
	return m
}

func (p *Party) SpendControlBudget(member *Member) bool {
	now := clock.NowMs()
	elapsedS := float64(now-member.ControlBudgetAtMs) / 1000.0
	if elapsedS < 0 {
		elapsedS = 0
	}
	member.ControlBudget = member.ControlBudget + elapsedS*config.ControlRatePerSecond
	if member.ControlBudget > config.ControlRatePerSecond {
		member.ControlBudget = config.ControlRatePerSecond
	}
	member.ControlBudgetAtMs = now
	if member.ControlBudget < 1.0 {
		return false
	}
	member.ControlBudget -= 1.0
	return true
}

func (p *Party) SpendFrameBudget(member *Member) bool {
	now := clock.NowMs()
	elapsedS := float64(now-member.FrameBudgetAtMs) / 1000.0
	if elapsedS < 0 {
		elapsedS = 0
	}
	member.FrameBudget += elapsedS * config.FrameRatePerSecond
	if member.FrameBudget > config.FrameRatePerSecond {
		member.FrameBudget = config.FrameRatePerSecond
	}
	member.FrameBudgetAtMs = now
	if member.FrameBudget < 1.0 {
		return false
	}
	member.FrameBudget -= 1.0
	return true
}

func (p *Party) MarkConnected(member *Member, connected bool) {
	member.Connected = connected
	member.LastSeenMs = clock.NowMs()
	p.Touch()
	p.refreshEmptiness()
}

func (p *Party) refreshEmptiness() {
	anyConn := false
	for _, m := range p.Members {
		if m.Connected {
			anyConn = true
			break
		}
	}
	if anyConn {
		p.EmptySinceMs = nil
	} else if p.EmptySinceMs == nil {
		now := clock.NowMs()
		p.EmptySinceMs = &now
	}
}

func (p *Party) ExpiredMembers(now int64) []*Member {
	var expired []*Member
	for _, m := range p.Members {
		if !m.Connected && now-m.LastSeenMs > config.DisconnectGraceMs {
			expired = append(expired, m)
		}
	}
	return expired
}

func (p *Party) IsExpired(now int64) bool {
	if now-p.CreatedAtMs > config.PartyMaxAgeMs {
		return true
	}
	if p.EmptySinceMs != nil {
		return now-*p.EmptySinceMs > config.EmptyPartyTTLMs
	}
	return false
}

func (p *Party) ToWire() map[string]interface{} {
	now := clock.NowMs()
	membersList := make([]*Member, 0, len(p.Members))
	for _, m := range p.Members {
		membersList = append(membersList, m)
	}
	sort.Slice(membersList, func(i, j int) bool {
		return membersList[i].JoinedAtMs < membersList[j].JoinedAtMs
	})

	membersWire := make([]map[string]interface{}, 0, len(membersList))
	for _, m := range membersList {
		membersWire = append(membersWire, m.ToWire())
	}

	return map[string]interface{}{
		"code":            p.Code,
		"createdAtMs":     p.CreatedAtMs,
		"maxMembers":      p.MaxMembers,
		"hostOnlyControl": p.HostOnlyControl,
		"members":         membersWire,
		"playback":        p.Playback.ToWire(now),
		"queue":           p.Playback.QueueToWire(),
		"chatMessages":    p.ChatHistory(),
		"pinnedMessageId": p.PinnedMessageId,
		"serverMs":        now,
	}
}

type PartyStore struct {
	mu      sync.RWMutex
	parties map[string]*Party
}

func NewPartyStore() *PartyStore {
	return &PartyStore{
		parties: make(map[string]*Party),
	}
}

func (s *PartyStore) Len() int {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return len(s.parties)
}

func (s *PartyStore) MemberCount() int {
	s.mu.RLock()
	parties := make([]*Party, 0, len(s.parties))
	for _, p := range s.parties {
		parties = append(parties, p)
	}
	s.mu.RUnlock()
	total := 0
	for _, p := range parties {
		p.mu.Lock()
		total += len(p.Members)
		p.mu.Unlock()
	}
	return total
}

func (s *PartyStore) Create() (*Party, error) {
	return s.CreateWithLimit(0)
}

func (s *PartyStore) CreateWithLimit(maxParties int) (*Party, error) {
	return s.CreateWithLimits(maxParties, 0)
}

func (s *PartyStore) CreateWithLimits(maxParties, maxMembers int) (*Party, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if maxParties > 0 && len(s.parties) >= maxParties {
		return nil, NewPartyError(503, "server_full", "The party server is busy. Please try again in a few minutes.")
	}

	for i := 0; i < 12; i++ {
		code := codes.NewCode()
		if _, exists := s.parties[code]; !exists {
			p := NewPartyWithMaxMembers(code, maxMembers)
			s.parties[code] = p
			return p, nil
		}
	}
	return nil, NewPartyError(503, "code_exhausted", "Could not allocate a party code.")
}

func (s *PartyStore) Get(code string) (*Party, error) {
	norm := codes.Normalise(code)
	s.mu.RLock()
	p, ok := s.parties[norm]
	s.mu.RUnlock()
	if !ok {
		return nil, NewPartyError(404, "no_such_party", "No party with that code.")
	}
	return p, nil
}

func (s *PartyStore) Find(code string) *Party {
	norm := codes.Normalise(code)
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.parties[norm]
}

func (s *PartyStore) Drop(code string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.parties, code)
}

func (s *PartyStore) All() []*Party {
	s.mu.RLock()
	defer s.mu.RUnlock()
	res := make([]*Party, 0, len(s.parties))
	for _, p := range s.parties {
		res = append(res, p)
	}
	return res
}

func (s *PartyStore) Sweep(now int64) []*Party {
	s.mu.Lock()
	defer s.mu.Unlock()

	var changed []*Party
	for code, party := range s.parties {
		party.Lock()
		gone := party.ExpiredMembers(now)
		for _, m := range gone {
			party.Remove(m.MemberId)
		}
		expired := party.IsExpired(now)
		party.Unlock()

		if expired {
			delete(s.parties, code)
			continue
		}
		if len(gone) > 0 {
			changed = append(changed, party)
		}
	}
	return changed
}

func randomHex(n int) string {
	b := make([]byte, n)
	rand.Read(b)
	return hex.EncodeToString(b)
}

func randomToken(n int) string {
	b := make([]byte, n)
	rand.Read(b)
	return hex.EncodeToString(b)
}
