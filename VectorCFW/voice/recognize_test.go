package main

import (
	"context"
	"crypto/tls"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"

	pb "github.com/digital-dream-labs/api/go/chipperpb"
	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials"
)

func TestHearCommands(t *testing.T) {
	model := os.Getenv("QUIETOS_VOSK_MODEL")
	if model == "" {
		t.Skip("QUIETOS_VOSK_MODEL is not set")
	}
	if _, err := exec.LookPath("espeak-ng"); err != nil {
		t.Skip("espeak-ng is not installed")
	}
	if err := loadSpeechModel(model); err != nil {
		t.Fatal(err)
	}

	cases := []struct {
		phrase string
		action string
	}{
		{"go to sleep", "intent_system_sleep"},
		{"fist bump", "intent_play_fistbump"},
		{"go to your charger", "intent_system_charger"},
		{"good night", "intent_greeting_goodnight"},
		{"music", "intent_quietos_kfc"},
		{"play music", "intent_quietos_kfc"},
	}
	for _, tc := range cases {
		t.Run(tc.phrase, func(t *testing.T) {
			pcm := synthPCM(t, tc.phrase)
			action, text := hearPCM(t, pcm, pb.AudioEncoding_LINEAR_PCM)
			if action != tc.action {
				t.Fatalf("heard %q as %s, want %s", text, action, tc.action)
			}
		})
	}

	t.Run("silence", func(t *testing.T) {
		pcm := make([]byte, 16000*2)
		action, text := hearPCM(t, pcm, pb.AudioEncoding_LINEAR_PCM)
		if action != "intent_system_noaudio" {
			t.Fatalf("silence heard %q as %s", text, action)
		}
	})

	t.Run("ogg", func(t *testing.T) {
		pcm := synthPCM(t, "go to your charger")
		ogg := synthOgg(t, pcm)
		action, text := hearPCM(t, ogg, pb.AudioEncoding_OGG_OPUS)
		if action != "intent_system_charger" {
			t.Fatalf("ogg heard %q as %s", text, action)
		}
	})

	t.Run("twice", func(t *testing.T) {
		for _, phrase := range []string{"music", "go to sleep"} {
			pcm := synthPCM(t, phrase)
			action, text := hearPCM(t, pcm, pb.AudioEncoding_LINEAR_PCM)
			want := "intent_quietos_kfc"
			if phrase == "go to sleep" {
				want = "intent_system_sleep"
			}
			if action != want {
				t.Fatalf("second listen heard %q as %s, want %s", text, action, want)
			}
		}
	})

	t.Run("ends after speech", func(t *testing.T) {
		pcm := append(synthPCM(t, "music"), make([]byte, 16000*2)...)
		h, err := newHearer()
		if err != nil {
			t.Fatal(err)
		}
		defer h.Close()
		matchedAt := -1
		step := 3840
		for off := 0; off < len(pcm); off += step {
			n := step
			if off+n > len(pcm) {
				n = len(pcm) - off
			}
			action, _, matched, err := h.Push(pcm[off:off+n], pb.AudioEncoding_LINEAR_PCM)
			if err != nil {
				t.Fatal(err)
			}
			if matched {
				if action != "intent_quietos_kfc" {
					t.Fatalf("matched %s", action)
				}
				matchedAt = off + n
				break
			}
		}
		if matchedAt < 0 {
			t.Fatal("music never matched before the stream ended")
		}
	})
}

func TestChipperStreamAndCheck(t *testing.T) {
	model := os.Getenv("QUIETOS_VOSK_MODEL")
	if model == "" {
		t.Skip("QUIETOS_VOSK_MODEL is not set")
	}
	dir := t.TempDir()
	certPath, keyPath := writeTestCert(t, dir)
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	ready := make(chan [2]string, 1)
	go func() {
		err := serve(ctx, runtimeConfig{
			Model:     model,
			Cert:      certPath,
			Key:       keyPath,
			GRPCAddr:  "127.0.0.1:0",
			CheckAddr: "127.0.0.1:0",
			Ready: func(grpcAddr, checkAddr string) {
				ready <- [2]string{grpcAddr, checkAddr}
			},
		})
		if err != nil {
			t.Errorf("serve: %v", err)
		}
	}()
	var addrs [2]string
	select {
	case addrs = <-ready:
	case <-time.After(2 * time.Minute):
		t.Fatal("chipper did not start")
	}

	pool, err := loadTrustPool(certPath)
	if err != nil {
		t.Fatal(err)
	}
	client := &http.Client{Timeout: 5 * time.Second}
	resp, err := client.Head("http://" + addrs[1] + "/ok?emresn=1")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 200 {
		t.Fatalf("http check status %d", resp.StatusCode)
	}
	httpsClient := &http.Client{
		Timeout: 5 * time.Second,
		Transport: &http.Transport{TLSClientConfig: &tls.Config{
			RootCAs:    pool,
			ServerName: "127.0.0.1",
		}},
	}
	resp, err = httpsClient.Head("https://" + addrs[1] + "/ok")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()

	conn, err := grpc.Dial(addrs[0], grpc.WithTransportCredentials(credentials.NewClientTLSFromCert(pool, "127.0.0.1")))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	stream, err := pb.NewChipperGrpcClient(conn).StreamingIntentGraph(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	pcm := synthPCM(t, "fist bump")
	go func() {
		first := true
		for len(pcm) > 0 {
			n := 3840
			if n > len(pcm) {
				n = len(pcm)
			}
			msg := &pb.StreamingIntentGraphRequest{InputAudio: pcm[:n]}
			if first {
				msg.Session = "test"
				msg.DeviceId = "vector"
				msg.AudioEncoding = pb.AudioEncoding_LINEAR_PCM
				first = false
			}
			if err := stream.Send(msg); err != nil {
				return
			}
			pcm = pcm[n:]
		}
		_ = stream.CloseSend()
	}()
	got, err := stream.Recv()
	if err != nil {
		t.Fatal(err)
	}
	if !got.IsFinal || got.GetIntentResult().GetAction() != "intent_play_fistbump" {
		t.Fatalf("stream response %+v", got.GetIntentResult())
	}
}

func hearPCM(t *testing.T, audio []byte, encoding pb.AudioEncoding) (string, string) {
	t.Helper()
	h, err := newHearer()
	if err != nil {
		t.Fatal(err)
	}
	defer h.Close()
	step := 3840
	if encoding == pb.AudioEncoding_OGG_OPUS {
		step = 400
	}
	for len(audio) > 0 {
		n := step
		if n > len(audio) {
			n = len(audio)
		}
		action, text, matched, err := h.Push(audio[:n], encoding)
		if err != nil {
			t.Fatal(err)
		}
		if matched {
			return action, text
		}
		audio = audio[n:]
	}
	return h.Finish()
}

func synthPCM(t *testing.T, phrase string) []byte {
	t.Helper()
	dir := t.TempDir()
	wav := filepath.Join(dir, "in.wav")
	pcm := filepath.Join(dir, "in.pcm")
	if out, err := exec.Command("espeak-ng", "-v", "en-us", "-s", "120", "-w", wav, phrase).CombinedOutput(); err != nil {
		t.Fatalf("espeak: %v %s", err, out)
	}
	if out, err := exec.Command("ffmpeg", "-y", "-i", wav, "-ac", "1", "-ar", "16000", "-f", "s16le", "-acodec", "pcm_s16le", pcm).CombinedOutput(); err != nil {
		t.Fatalf("ffmpeg pcm: %v %s", err, out)
	}
	buf, err := os.ReadFile(pcm)
	if err != nil {
		t.Fatal(err)
	}
	return buf
}

func synthOgg(t *testing.T, pcm []byte) []byte {
	t.Helper()
	dir := t.TempDir()
	raw := filepath.Join(dir, "in.pcm")
	ogg := filepath.Join(dir, "in.ogg")
	if err := os.WriteFile(raw, pcm, 0o644); err != nil {
		t.Fatal(err)
	}
	if out, err := exec.Command("ffmpeg", "-y", "-f", "s16le", "-ar", "16000", "-ac", "1", "-i", raw,
		"-c:a", "libopus", "-ar", "16000", "-ac", "1", "-b:a", "32k", "-frame_duration", "60", ogg).CombinedOutput(); err != nil {
		t.Fatalf("ffmpeg ogg: %v %s", err, out)
	}
	buf, err := os.ReadFile(ogg)
	if err != nil {
		t.Fatal(err)
	}
	return buf
}

func writeTestCert(t *testing.T, dir string) (string, string) {
	t.Helper()
	cert := filepath.Join(dir, "cert.pem")
	key := filepath.Join(dir, "key.pem")
	cmd := exec.Command("openssl", "req", "-x509", "-newkey", "rsa:2048", "-sha256", "-days", "30", "-nodes",
		"-keyout", key, "-out", cert, "-subj", "/CN=127.0.0.1",
		"-addext", "subjectAltName=IP:127.0.0.1,DNS:localhost",
		"-addext", "basicConstraints=critical,CA:TRUE",
		"-addext", "keyUsage=critical,digitalSignature,keyEncipherment,keyCertSign",
		"-addext", "extendedKeyUsage=serverAuth")
	if out, err := cmd.CombinedOutput(); err != nil {
		t.Fatalf("openssl: %v %s", err, out)
	}
	return cert, key
}
