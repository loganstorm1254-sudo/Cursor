package main

import (
	"encoding/binary"
	"encoding/json"
	"fmt"
	"log"
	"math"
	"os"
	"strings"
	"sync"
	"unsafe"

	pb "github.com/digital-dream-labs/api/go/chipperpb"
)

/*
#cgo CFLAGS: -I${SRCDIR}/include
#include "opus_min.h"
#include "vosk_api.h"
#include <stdlib.h>
*/
import "C"

var (
	voskMu      sync.Mutex
	voskModel   *C.VoskModel
	voskGrammar string
)

func loadSpeechModel(path string) error {
	voskMu.Lock()
	defer voskMu.Unlock()
	if voskModel != nil {
		return nil
	}
	C.vosk_set_log_level(C.int(-1))
	cpath := C.CString(path)
	defer C.free(unsafe.Pointer(cpath))
	model := C.vosk_model_new(cpath)
	if model == nil {
		return fmt.Errorf("could not load speech model %s", path)
	}
	voskModel = model
	voskGrammar = grammarJSON(model)
	log.Printf("speech model ready, grammar %s", voskGrammar)
	return nil
}

func grammarJSON(model *C.VoskModel) string {
	keep := make([]string, 0, len(grammarPhrases))
	for _, phrase := range grammarPhrases {
		if phrase == "[unk]" {
			keep = append(keep, phrase)
			continue
		}
		ok := true
		for _, word := range splitWords(phrase) {
			cw := C.CString(word)
			id := C.vosk_model_find_word(model, cw)
			C.free(unsafe.Pointer(cw))
			if id < 0 {
				log.Printf("speech: dropping %q, the model has no word %q", phrase, word)
				ok = false
				break
			}
		}
		if ok {
			keep = append(keep, phrase)
		}
	}
	buf, err := json.Marshal(keep)
	if err != nil || len(keep) == 0 {
		return ""
	}
	return string(buf)
}

func splitWords(phrase string) []string {
	return strings.Fields(phrase)
}

type hearer struct {
	rec     *C.VoskRecognizer
	dec     *opusState
	hits    int
	last    string
	heard   string
	voiced  int
	silence int
	ended   bool
}

func newHearer() (*hearer, error) {
	voskMu.Lock()
	defer voskMu.Unlock()
	if voskModel == nil {
		return nil, fmt.Errorf("speech model is not loaded")
	}
	var rec *C.VoskRecognizer
	if voskGrammar != "" {
		g := C.CString(voskGrammar)
		rec = C.vosk_recognizer_new_grm(voskModel, 16000, g)
		C.free(unsafe.Pointer(g))
	}
	if rec == nil {
		log.Printf("speech: grammar recognizer unavailable, using the full model")
		rec = C.vosk_recognizer_new(voskModel, 16000)
	}
	if rec == nil {
		return nil, fmt.Errorf("could not create a recognizer")
	}
	C.vosk_recognizer_set_max_alternatives(rec, 5)
	return &hearer{rec: rec, dec: &opusState{}}, nil
}

func (h *hearer) Close() {
	if h == nil {
		return
	}
	voskMu.Lock()
	if h.rec != nil {
		C.vosk_recognizer_free(h.rec)
		h.rec = nil
	}
	voskMu.Unlock()
	h.dec.Close()
}

// Push turns one cloud audio chunk into an intent when a command is ready.
// matched is false while he is still talking.
func (h *hearer) Push(audio []byte, encoding pb.AudioEncoding) (action, text string, matched bool, err error) {
	pcm, err := h.dec.pcm(audio, encoding)
	if err != nil || len(pcm) == 0 {
		return "", "", false, err
	}
	if len(pcm)%2 == 1 {
		pcm = pcm[:len(pcm)-1]
	}
	samples := len(pcm) / 2
	if rms(pcm) >= 250 {
		h.voiced += samples
		h.silence = 0
	} else if h.voiced > 0 {
		h.silence += samples
	}
	voskMu.Lock()
	defer voskMu.Unlock()
	n := C.vosk_recognizer_accept_waveform(h.rec, (*C.char)(unsafe.Pointer(&pcm[0])), C.int(len(pcm)))
	if n < 0 {
		return "", "", false, fmt.Errorf("recognizer rejected audio")
	}
	if n == 1 {
		raw := C.GoString(C.vosk_recognizer_result(h.rec))
		if os.Getenv("QUIETOS_VOSK_DEBUG") == "1" {
			log.Printf("vosk result %s", raw)
		}
		action, text, matched = bestCommand(textsFromVosk(raw))
		if text != "" {
			h.heard = text
		}
		if matched && h.enoughVoiceFor(action) {
			h.hits = 0
			return action, text, true, nil
		}
		matched = false
	}
	raw := C.GoString(C.vosk_recognizer_partial_result(h.rec))
	if os.Getenv("QUIETOS_VOSK_DEBUG") == "1" {
		log.Printf("vosk partial %s", raw)
	}
	action, text, matched = bestCommand(textsFromVosk(raw))
	if matched {
		if action == h.last {
			h.hits++
		} else {
			h.last = action
			h.hits = 1
		}
		// One clear partial is enough. Waiting for a second pass keeps the
		// blue listening face up after he has already said the command.
		if h.hits >= 1 && h.enoughVoiceFor(action) {
			return action, text, true, nil
		}
	} else {
		h.hits = 0
		h.last = ""
	}
	// The robot keeps the mic open until chipper answers. If he has
	// finished talking and the word never showed up as a partial, close
	// the listen here instead of waiting out the stream timeout.
	if !h.ended && h.voiced >= 16000/5 && h.silence >= 16000*7/10 {
		h.ended = true
		endAction, endText := h.finishLocked()
		if endAction == "" {
			endAction = "intent_system_noaudio"
		}
		return endAction, endText, true, nil
	}
	return "", text, false, nil
}

func (h *hearer) enoughVoice() bool {
	return h.enoughVoiceFor("")
}

func (h *hearer) enoughVoiceFor(action string) bool {
	need := 16000 / 4
	if action == "intent_quietos_kfc" {
		need = 16000 / 8
	}
	return h.voiced >= need
}

func rms(pcm []byte) float64 {
	if len(pcm) < 2 {
		return 0
	}
	var sum float64
	n := 0
	for i := 0; i+1 < len(pcm); i += 2 {
		s := int16(binary.LittleEndian.Uint16(pcm[i:]))
		sum += float64(s) * float64(s)
		n++
	}
	if n == 0 {
		return 0
	}
	return math.Sqrt(sum / float64(n))
}

func (h *hearer) Finish() (action, text string) {
	voskMu.Lock()
	defer voskMu.Unlock()
	return h.finishLocked()
}

func (h *hearer) finishLocked() (action, text string) {
	// A little silence lets the last word finish before the final transcript.
	silence := make([]byte, 16000)
	n := C.vosk_recognizer_accept_waveform(h.rec, (*C.char)(unsafe.Pointer(&silence[0])), C.int(len(silence)))
	var early string
	if n == 1 {
		early = C.GoString(C.vosk_recognizer_result(h.rec))
	}
	raw := C.GoString(C.vosk_recognizer_final_result(h.rec))
	if os.Getenv("QUIETOS_VOSK_DEBUG") == "1" {
		log.Printf("vosk final %s", raw)
	}
	if action, text, ok := bestCommand(textsFromVosk(early)); ok && h.enoughVoice() {
		return action, text
	}
	action, text, ok := bestCommand(textsFromVosk(raw))
	if text == "" {
		text = h.heard
	}
	if ok && h.enoughVoice() {
		return action, text
	}
	if text == "" {
		return "intent_system_noaudio", ""
	}
	return "intent_quietos_unmatched", text
}

type opusState struct {
	ogg *oggDemux
	dec *C.OpusDecoder
}

func (s *opusState) Close() {
	if s != nil && s.dec != nil {
		C.opus_decoder_destroy(s.dec)
		s.dec = nil
	}
}

func (s *opusState) pcm(audio []byte, encoding pb.AudioEncoding) ([]byte, error) {
	if len(audio) == 0 {
		return nil, nil
	}
	if encoding != pb.AudioEncoding_OGG_OPUS {
		return audio, nil
	}
	if s.ogg == nil {
		s.ogg = &oggDemux{}
	}
	packets, err := s.ogg.Push(audio)
	if err != nil {
		return nil, err
	}
	var pcm []byte
	for _, pkt := range packets {
		if len(pkt) >= 8 && string(pkt[:8]) == "OpusHead" {
			if err := s.openDecoder(pkt); err != nil {
				return nil, err
			}
			continue
		}
		if len(pkt) >= 8 && string(pkt[:8]) == "OpusTags" {
			continue
		}
		if s.dec == nil {
			if err := s.openDecoder(nil); err != nil {
				return nil, err
			}
		}
		samples := make([]int16, 5760)
		n := C.opus_decode(s.dec, (*C.uchar)(unsafe.Pointer(&pkt[0])), C.opus_int32(len(pkt)),
			(*C.opus_int16)(unsafe.Pointer(&samples[0])), 5760, 0)
		if n < 0 {
			return nil, fmt.Errorf("opus decode failed (%d)", int(n))
		}
		for i := 0; i < int(n); i++ {
			var buf [2]byte
			binary.LittleEndian.PutUint16(buf[:], uint16(samples[i]))
			pcm = append(pcm, buf[:]...)
		}
	}
	return pcm, nil
}

func (s *opusState) openDecoder(head []byte) error {
	rate := 16000
	channels := 1
	if len(head) >= 19 && string(head[:8]) == "OpusHead" {
		channels = int(head[9])
		rate = int(binary.LittleEndian.Uint32(head[12:16]))
	}
	if channels != 1 {
		return fmt.Errorf("voice audio has %d channels", channels)
	}
	if rate != 8000 && rate != 12000 && rate != 16000 && rate != 24000 && rate != 48000 {
		rate = 16000
	}
	// Always decode to 16 kHz. That is what the recognizer was opened with,
	// and libopus resamples when the header names a different rate.
	if s.dec != nil {
		return nil
	}
	var errCode C.int
	dec := C.opus_decoder_create(16000, 1, &errCode)
	if dec == nil || errCode != 0 {
		return fmt.Errorf("opus decoder create failed (%d)", int(errCode))
	}
	s.dec = dec
	return nil
}
