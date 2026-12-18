package main

import "testing"

func TestCommandIntent(t *testing.T) {
	cases := []struct {
		in     string
		action string
		ok     bool
	}{
		{"go to sleep", "intent_system_sleep", true},
		{"Go to sleep!", "intent_system_sleep", true},
		{"time for bed", "intent_system_sleep", true},
		{"good night", "intent_greeting_goodnight", true},
		{"goodnight vector", "intent_greeting_goodnight", true},
		{"fist bump", "intent_play_fistbump", true},
		{"give me a fist bump", "intent_play_fistbump", true},
		{"go home", "intent_system_charger", true},
		{"go to your charger", "intent_system_charger", true},
		{"kfc", "intent_quietos_kfc", true},
		{"play kfc", "intent_quietos_kfc", true},
		{"music", "intent_quietos_kfc", true},
		{"play music", "intent_quietos_kfc", true},
		{"sleep", "intent_system_sleep", true},
		{"[unk]", "", false},
		{"unk", "", false},
		{"what time is it", "", false},
		{"", "", false},
		{"goodbye", "", false},
	}
	for _, tc := range cases {
		action, ok := CommandIntent(tc.in)
		if action != tc.action || ok != tc.ok {
			t.Errorf("%q -> %q %v, want %q %v", tc.in, action, ok, tc.action, tc.ok)
		}
	}
}

func TestBestCommandPrefersARealIntent(t *testing.T) {
	raw := `{"alternatives":[{"text":"what time is it"},{"text":"go to sleep"}]}`
	action, text, ok := bestCommand(textsFromVosk(raw))
	if !ok || action != "intent_system_sleep" || text != "go to sleep" {
		t.Fatalf("got %q %q %v", action, text, ok)
	}
}
