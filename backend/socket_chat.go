package main

import (
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/clock"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/hub"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/party"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/protocol"
)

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
