package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"sync"
	"time"
	_ "embed"
)

//go:embed page.html
var pageHTML []byte

type driveRequest struct {
	Left  float64 `json:"left"`
	Right float64 `json:"right"`
}

type driveServer struct {
	engine string
	mu     sync.Mutex
	active bool
}

func (s *driveServer) talk(msg string) (string, error) {
	conn, err := net.DialTimeout("udp", s.engine, 300*time.Millisecond)
	if err != nil {
		return "", err
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(300 * time.Millisecond))
	if _, err := conn.Write([]byte(msg)); err != nil {
		return "", err
	}
	buf := make([]byte, 64)
	n, err := conn.Read(buf)
	if err != nil {
		return "", err
	}
	return string(buf[:n]), nil
}

func (s *driveServer) start() error {
	deadline := time.Now().Add(4 * time.Second)
	for {
		reply, err := s.talk("C\n")
		if err == nil && len(reply) >= 4 && reply[3] == '1' {
			s.mu.Lock()
			s.active = true
			s.mu.Unlock()
			return nil
		}
		if time.Now().After(deadline) {
			if err != nil {
				return err
			}
			return fmt.Errorf("robot did not take controller")
		}
		time.Sleep(100 * time.Millisecond)
	}
}

func (s *driveServer) stop() {
	s.mu.Lock()
	s.active = false
	s.mu.Unlock()
	_, _ = s.talk("S\n")
}

func writeJSON(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(body)
}

func main() {
	cert := flag.String("cert", "", "TLS certificate")
	key := flag.String("key", "", "TLS key")
	httpsAddr := flag.String("https", ":8214", "HTTPS listen address")
	engine := flag.String("engine", "127.0.0.1:8216", "engine drive socket")
	flag.Parse()

	srv := &driveServer{engine: *engine}
	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write(pageHTML)
	})
	mux.HandleFunc("/api/start", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "POST only", http.StatusMethodNotAllowed)
			return
		}
		if err := srv.start(); err != nil {
			http.Error(w, err.Error(), http.StatusServiceUnavailable)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	})
	mux.HandleFunc("/api/drive", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "POST only", http.StatusMethodNotAllowed)
			return
		}
		srv.mu.Lock()
		active := srv.active
		srv.mu.Unlock()
		if !active {
			http.Error(w, "controller is stopped", http.StatusConflict)
			return
		}
		var req driveRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			http.Error(w, "bad drive", http.StatusBadRequest)
			return
		}
		msg := fmt.Sprintf("D %.2f %.2f\n", req.Left, req.Right)
		if _, err := srv.talk(msg); err != nil {
			http.Error(w, err.Error(), http.StatusServiceUnavailable)
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	})
	mux.HandleFunc("/api/stop", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "POST only", http.StatusMethodNotAllowed)
			return
		}
		srv.stop()
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	})

	log.Printf("controller dashboard on https://0.0.0.0%s", *httpsAddr)
	log.Fatal(http.ListenAndServeTLS(*httpsAddr, *cert, *key, mux))
}
