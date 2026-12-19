package main

import (
	"context"
	"crypto/tls"
	"crypto/x509"
	"fmt"
	"io"
	"log"
	"net"
	"os"
	"os/exec"
	"strings"
	"time"

	pb "github.com/digital-dream-labs/api/go/chipperpb"
	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials"
)

type chipperServer struct {
	pb.UnimplementedChipperGrpcServer
}

func (s *chipperServer) StreamingIntentGraph(stream pb.ChipperGrpc_StreamingIntentGraphServer) error {
	hear, err := newHearer()
	if err != nil {
		return err
	}
	defer hear.Close()

	var session, device string
	var encoding pb.AudioEncoding
	sawEncoding := false
	for {
		msg, err := stream.Recv()
		if err == io.EOF {
			break
		}
		if err != nil {
			return err
		}
		if msg.Session != "" {
			session = msg.Session
		}
		if msg.DeviceId != "" {
			device = msg.DeviceId
		}
		if !sawEncoding {
			encoding = msg.AudioEncoding
			sawEncoding = true
		}
		action, text, matched, err := hear.Push(msg.InputAudio, encoding)
		if err != nil {
			log.Printf("voice audio: %v", err)
			continue
		}
		if matched {
			log.Printf("voice command %s (%q)", action, text)
			// Answer the robot before starting the clip so the listening
			// face drops as soon as the words are heard.
			if err := sendIntent(stream, session, device, quietIntent(action), text); err != nil {
				return err
			}
			startKFCPlay(action)
			return nil
		}
	}
	action, text := hear.Finish()
	log.Printf("voice command %s (%q)", action, text)
	if err := sendIntent(stream, session, device, quietIntent(action), text); err != nil {
		return err
	}
	startKFCPlay(action)
	return nil
}

func quietIntent(action string) string {
	if action == "intent_quietos_kfc" {
		return "intent_system_noaudio"
	}
	return action
}

// startKFCPlay runs the face clip outside this process. A fresh transient
// unit each time means a second "music" is not refused because the first
// unit name is still loaded.
func startKFCPlay(action string) {
	if action != "intent_quietos_kfc" {
		return
	}
	script := "/anki/bin/quietos-play-kfc.sh"
	if _, err := os.Stat(script); err != nil {
		log.Printf("kfc clip missing: %v", err)
		return
	}
	cmd := exec.Command("/bin/systemd-run", "--quiet", "--no-block", "--collect",
		"--property=TimeoutStartSec=infinity", "--property=RuntimeMaxSec=infinity",
		"/bin/sh", script)
	if err := cmd.Run(); err != nil {
		log.Printf("kfc play: %v", err)
		fallback := exec.Command("/usr/bin/setsid", "/bin/sh", script)
		if err := fallback.Start(); err != nil {
			log.Printf("kfc play fallback: %v", err)
		} else {
			_ = fallback.Process.Release()
		}
	}
}

func (s *chipperServer) StreamingConnectionCheck(stream pb.ChipperGrpc_StreamingConnectionCheckServer) error {
	var frames uint32
	for {
		msg, err := stream.Recv()
		if err == io.EOF {
			break
		}
		if err != nil {
			return err
		}
		if len(msg.InputAudio) > 0 {
			frames++
		}
	}
	return stream.Send(&pb.ConnectionCheckResponse{
		Status:         "Success",
		FramesReceived: frames,
	})
}

type intentSender interface {
	Send(*pb.IntentGraphResponse) error
}

func sendIntent(stream intentSender, session, device, action, text string) error {
	conf := float32(0.95)
	if action == "intent_system_noaudio" || action == "intent_quietos_unmatched" {
		conf = 0.2
	}
	return stream.Send(&pb.IntentGraphResponse{
		Session:      session,
		DeviceId:     device,
		ResponseType: pb.IntentGraphMode_INTENT,
		IsFinal:      true,
		IntentResult: &pb.IntentResult{
			QueryText:        text,
			Action:           action,
			IntentConfidence: conf,
		},
	})
}

type runtimeConfig struct {
	Model     string
	Cert      string
	Key       string
	GRPCAddr  string
	CheckAddr string
	Ready     func(grpcAddr, checkAddr string)
}

func serve(ctx context.Context, cfg runtimeConfig) error {
	if err := loadSpeechModel(cfg.Model); err != nil {
		return err
	}
	cert, err := tls.LoadX509KeyPair(cfg.Cert, cfg.Key)
	if err != nil {
		return fmt.Errorf("voice certificate: %w", err)
	}
	grpcLn, err := net.Listen("tcp", cfg.GRPCAddr)
	if err != nil {
		return err
	}
	checkLn, err := net.Listen("tcp", cfg.CheckAddr)
	if err != nil {
		grpcLn.Close()
		return err
	}
	defer grpcLn.Close()
	defer checkLn.Close()

	gs := grpc.NewServer(grpc.Creds(credentials.NewTLS(&tls.Config{
		Certificates: []tls.Certificate{cert},
		MinVersion:   tls.VersionTLS12,
	})))
	pb.RegisterChipperGrpcServer(gs, &chipperServer{})

	errCh := make(chan error, 2)
	go func() {
		errCh <- gs.Serve(grpcLn)
	}()
	go func() {
		errCh <- serveCheck(checkLn, cert)
	}()

	log.Printf("voice listening grpc %s check %s", grpcLn.Addr(), checkLn.Addr())
	if cfg.Ready != nil {
		cfg.Ready(grpcLn.Addr().String(), checkLn.Addr().String())
	}
	notifyReady()

	select {
	case <-ctx.Done():
		gs.GracefulStop()
		return nil
	case err := <-errCh:
		gs.Stop()
		return err
	}
}

func serveCheck(ln net.Listener, cert tls.Certificate) error {
	for {
		conn, err := ln.Accept()
		if err != nil {
			return err
		}
		go handleCheck(conn, cert)
	}
}

func handleCheck(conn net.Conn, cert tls.Certificate) {
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(8 * time.Second))
	buf := make([]byte, 1)
	n, err := conn.Read(buf)
	if err != nil || n != 1 {
		return
	}
	wrapped := &prefixConn{Conn: conn, first: buf[0]}
	if buf[0] == 0x16 {
		tlsConn := tls.Server(wrapped, &tls.Config{
			Certificates: []tls.Certificate{cert},
			MinVersion:   tls.VersionTLS12,
		})
		if err := tlsConn.Handshake(); err != nil {
			log.Printf("voice check tls: %v", err)
			return
		}
		readHTTPHead(tlsConn)
		writeCheckOK(tlsConn)
		return
	}
	readHTTPHead(wrapped)
	writeCheckOK(wrapped)
}

func readHTTPHead(conn net.Conn) {
	_ = conn.SetReadDeadline(time.Now().Add(2 * time.Second))
	buf := make([]byte, 1024)
	got := make([]byte, 0, 1024)
	for !strings.Contains(string(got), "\r\n\r\n") && len(got) < 8192 {
		n, err := conn.Read(buf)
		if n > 0 {
			got = append(got, buf[:n]...)
		}
		if err != nil {
			break
		}
	}
	_ = conn.SetDeadline(time.Time{})
}

func writeCheckOK(conn net.Conn) {
	// The cloud client only checks that the request completes. Status is ignored.
	_, _ = conn.Write([]byte("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"))
}

type prefixConn struct {
	net.Conn
	first byte
	used  bool
}

func (p *prefixConn) Read(b []byte) (int, error) {
	if !p.used {
		if len(b) == 0 {
			return 0, nil
		}
		b[0] = p.first
		p.used = true
		if len(b) == 1 {
			return 1, nil
		}
		n, err := p.Conn.Read(b[1:])
		return n + 1, err
	}
	return p.Conn.Read(b)
}

func notifyReady() {
	sock := os.Getenv("NOTIFY_SOCKET")
	if sock == "" {
		return
	}
	name := sock
	if strings.HasPrefix(sock, "@") {
		name = "\x00" + sock[1:]
	}
	conn, err := net.DialUnix("unixgram", nil, &net.UnixAddr{Name: name, Net: "unixgram"})
	if err != nil {
		log.Printf("systemd notify: %v", err)
		return
	}
	defer conn.Close()
	_, _ = conn.Write([]byte("READY=1\n"))
}

func loadTrustPool(path string) (*x509.CertPool, error) {
	pem, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	pool := x509.NewCertPool()
	if !pool.AppendCertsFromPEM(pem) {
		return nil, fmt.Errorf("no certificate in %s", path)
	}
	return pool, nil
}
