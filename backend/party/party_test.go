package party

import (
	"fmt"
	"github.com/KabirSinghBhatia/LilyBloomMusic/backend/codes"
	"testing"
)

func TestCodeNormalisation(t *testing.T) {
	cases := []struct {
		in   string
		want string
	}{
		{"abc-def", "ABCDEF"},
		{"o 1 l i", "0111"},
		{" 123 456 ", "123456"},
	}
	for _, c := range cases {
		got := codes.Normalise(c.in)
		if got != c.want {
			t.Errorf("Normalise(%q) = %q, want %q", c.in, got, c.want)
		}
	}
}

func TestPartyCreationAndJoin(t *testing.T) {
	store := NewPartyStore()
	p, err := store.Create()
	if err != nil {
		t.Fatalf("Failed to create party: %v", err)
	}

	avatar := "https://example.com/a.png"
	m1, err := p.Join("user1", "device1", "Alice", &avatar, "")
	if err != nil {
		t.Fatalf("Join failed: %v", err)
	}
	if !m1.IsHost {
		t.Errorf("First member should be host")
	}

	oldToken := m1.Token
	m1Again, err := p.Join("user1", "device1", "Alice New", &avatar, m1.Token)
	if err != nil {
		t.Fatalf("Re-join failed: %v", err)
	}
	if m1Again.MemberId != m1.MemberId {
		t.Errorf("Re-join should maintain same memberId")
	}
	if m1Again.Token != oldToken {
		t.Errorf("Re-join must not rotate the token; a lost response would lock the device out")
	}
	if m1Again.DisplayName != "Alice New" {
		t.Errorf("Re-join should update displayName")
	}
}

func TestPartyHasNoMemberLimit(t *testing.T) {
	p := NewPartyWithMaxMembers("TEST12", 10)
	for i := 0; i < 25; i++ {
		if _, err := p.Join(fmt.Sprintf("u%d", i), fmt.Sprintf("d%d", i), fmt.Sprintf("User%d", i), nil, ""); err != nil {
			t.Fatalf("Join %d failed: %v", i, err)
		}
	}
	if len(p.Members) != 25 {
		t.Fatalf("expected 25 members, got %d", len(p.Members))
	}
	if p.MaxMembers != 0 {
		t.Fatalf("expected maxMembers 0 for unlimited, got %d", p.MaxMembers)
	}
	host := p.Host()
	if err := p.SetMaxMembers(host, 2); err != nil {
		t.Fatalf("legacy setMaxMembers failed: %v", err)
	}
	if p.MaxMembers != 0 {
		t.Fatalf("legacy setMaxMembers restored a limit: %d", p.MaxMembers)
	}
}

func TestPartyChatLifecycle(t *testing.T) {
	p := NewParty("CHAT12")
	host, _ := p.Join("u1", "d1", "Host", nil, "")
	listener, _ := p.Join("u2", "d2", "Listener", nil, "")
	other, _ := p.Join("u3", "d3", "Other", nil, "")

	message, err := p.SendChat(listener, "client-1", " hello room ", nil, "")
	if err != nil {
		t.Fatalf("SendChat failed: %v", err)
	}
	if message.Text != "hello room" {
		t.Fatalf("message was not trimmed: %q", message.Text)
	}
	again, err := p.SendChat(listener, "client-1", "hello room", nil, "")
	if err != nil || again.Id != message.Id || len(p.ChatMessages) != 1 {
		t.Fatalf("clientId dedupe failed: message=%+v err=%v history=%d", again, err, len(p.ChatMessages))
	}
	reply, err := p.SendChat(host, "client-2", "welcome", &message.Id, "")
	if err != nil || reply.ReplyToId == nil || *reply.ReplyToId != message.Id {
		t.Fatalf("reply failed: %+v err=%v", reply, err)
	}
	if history := p.ChatHistory(); len(history) != 2 || history[0].Id != message.Id {
		t.Fatalf("history catch-up failed: %+v", history)
	}
	if wire := p.ToWire(); wire["maxMembers"] != 0 {
		t.Fatalf("snapshot maxMembers = %v, want 0", wire["maxMembers"])
	} else if messages, ok := wire["chatMessages"].([]*ChatMessage); !ok || len(messages) != 2 {
		t.Fatalf("snapshot chatMessages missing: %T %v", wire["chatMessages"], wire["chatMessages"])
	}

	reacted, err := p.ReactToChat(other, message.Id, "❤️")
	if err != nil || len(reacted.Reactions["❤️"]) != 1 {
		t.Fatalf("react failed: %+v err=%v", reacted, err)
	}
	reacted, err = p.ReactToChat(other, message.Id, "❤️")
	if err != nil || len(reacted.Reactions["❤️"]) != 0 {
		t.Fatalf("reaction toggle off failed: %+v err=%v", reacted, err)
	}

	if _, err := p.DeleteChat(other, message.Id); err == nil {
		t.Fatalf("non-owner non-host delete was allowed")
	}
	deleted, err := p.DeleteChat(host, message.Id)
	if err != nil || !deleted.Deleted || deleted.Text != "" {
		t.Fatalf("host delete failed: %+v err=%v", deleted, err)
	}

	if err := p.SetChatMuted(listener, other.MemberId, true); err == nil {
		t.Fatalf("non-host mute was allowed")
	}
	if err := p.SetChatMuted(host, listener.MemberId, true); err != nil {
		t.Fatalf("host mute failed: %v", err)
	}
	if _, err := p.SendChat(listener, "client-3", "muted", nil, ""); err == nil {
		t.Fatalf("muted member could send chat")
	} else if pe, ok := err.(*PartyError); !ok || pe.Code != "chat_muted" {
		t.Fatalf("muted error = %v, want chat_muted", err)
	}
	if err := p.SetChatMuted(host, listener.MemberId, false); err != nil {
		t.Fatalf("host unmute failed: %v", err)
	}
	if _, err := p.SendChat(listener, "client-4", "too soon", nil, ""); err == nil {
		t.Fatalf("chat cooldown was not enforced")
	} else if pe, ok := err.(*PartyError); !ok || pe.Code != "chat_cooldown" {
		t.Fatalf("cooldown error = %v, want chat_cooldown", err)
	}
	listener.LastChatAtMs = 0
	if _, err := p.SendChat(listener, "client-4", "back again", nil, ""); err != nil {
		t.Fatalf("unmuted member could not send chat: %v", err)
	}
	if _, err := p.SendChat(listener, "client-5", "   ", nil, ""); err == nil {
		t.Fatalf("empty chat was accepted")
	}
}
