package main

import (
	"encoding/json"
	"strings"
)

// Phrases the on-robot recognizer is allowed to hear. Anything else should
// come back as [unk] instead of a random sentence.
var grammarPhrases = []string{
	"kfc",
	"play kfc",
	"music",
	"play music",
	"go to sleep",
	"go to bed",
	"time to sleep",
	"time for bed",
	"good night",
	"goodnight",
	"night night",
	"fist bump",
	"do a fist bump",
	"give me a fist bump",
	"bump fists",
	"go home",
	"come home",
	"go to your home",
	"go to the charger",
	"go to your charger",
	"find your charger",
	"return to your charger",
	"[unk]",
}

func normalizeHeard(text string) string {
	text = strings.ToLower(text)
	var b strings.Builder
	prevSpace := true
	for _, r := range text {
		switch {
		case r >= 'a' && r <= 'z':
			b.WriteRune(r)
			prevSpace = false
		case r == ' ' || r == '\t' || r == '\n':
			if !prevSpace {
				b.WriteByte(' ')
				prevSpace = true
			}
		default:
			if !prevSpace {
				b.WriteByte(' ')
				prevSpace = true
			}
		}
	}
	return strings.TrimSpace(b.String())
}

func hasWord(text, word string) bool {
	return strings.Contains(" "+text+" ", " "+word+" ")
}

// CommandIntent maps a transcript onto the cloud intent names Vector already
// has behaviors for. Empty when the words are not one of the known commands.
func CommandIntent(text string) (string, bool) {
	t := normalizeHeard(text)
	if t == "" || t == "unk" {
		return "", false
	}
	// Clip triggers first so short words like kfc never fall through to sleep.
	if hasWord(t, "kfc") || hasWord(t, "music") {
		return "intent_quietos_kfc", true
	}
	if hasWord(t, "fist") || hasWord(t, "bump") || hasWord(t, "fistbump") {
		return "intent_play_fistbump", true
	}
	if hasWord(t, "home") || hasWord(t, "charger") || hasWord(t, "dock") {
		return "intent_system_charger", true
	}
	if strings.Contains(t, "good night") || hasWord(t, "goodnight") || strings.Contains(t, "night night") {
		return "intent_greeting_goodnight", true
	}
	if hasWord(t, "sleep") || hasWord(t, "bed") || hasWord(t, "nap") {
		return "intent_system_sleep", true
	}
	return "", false
}

type voskJSON struct {
	Text         string `json:"text"`
	Partial      string `json:"partial"`
	Alternatives []struct {
		Text string `json:"text"`
	} `json:"alternatives"`
}

// textsFromVosk pulls the transcript candidates out of a recognizer JSON blob.
func textsFromVosk(raw string) []string {
	var parsed voskJSON
	if err := json.Unmarshal([]byte(raw), &parsed); err != nil {
		return nil
	}
	var out []string
	for _, alt := range parsed.Alternatives {
		if alt.Text != "" {
			out = append(out, alt.Text)
		}
	}
	if parsed.Text != "" {
		out = append(out, parsed.Text)
	}
	if parsed.Partial != "" {
		out = append(out, parsed.Partial)
	}
	return out
}

// bestCommand returns the first candidate that is one of the known commands.
func bestCommand(candidates []string) (action, text string, ok bool) {
	for _, c := range candidates {
		if action, ok = CommandIntent(c); ok {
			return action, normalizeHeard(c), true
		}
	}
	if len(candidates) > 0 {
		return "", normalizeHeard(candidates[0]), false
	}
	return "", "", false
}
