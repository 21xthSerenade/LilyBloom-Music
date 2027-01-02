package party

import (
	"fmt"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/config"
	"strings"
	"unicode/utf8"
)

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
	if image != "" && (!(strings.HasPrefix(image, "data:image/jpeg;base64,") || strings.HasPrefix(image, "data:image/gif;base64,") || strings.HasPrefix(image, "data:video/mp4;base64,")) || len(image) > 1000000) {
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
	now := clock.NowMs()
	if retryAfterMs := member.LastChatAtMs + config.ChatCooldownMs - now; retryAfterMs > 0 {
		return nil, NewPartyError(429, "chat_cooldown", fmt.Sprintf("Wait %d seconds before sending another chat message.", (retryAfterMs+999)/1000))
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
		AtMs:        now,
		ReplyToId:   replyToId,
		Reactions:   make(map[string][]string),
	}
	member.LastChatAtMs = now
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
