package party

import (
	"crypto/subtle"
	"sort"
	"sync"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
)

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
