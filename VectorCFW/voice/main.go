package main

import (
	"context"
	"flag"
	"log"
	"os"
	"os/signal"
	"syscall"
)

func main() {
	model := flag.String("model", "/anki/data/quietos/vosk-model-small-en-us-0.15", "speech model directory")
	cert := flag.String("cert", "/anki/etc/quietos-chipper.crt", "tls certificate")
	key := flag.String("key", "/anki/etc/quietos-chipper.key", "tls private key")
	grpcAddr := flag.String("grpc", "127.0.0.1:8443", "chipper listen address")
	checkAddr := flag.String("check", "127.0.0.1:8084", "connection-check listen address")
	flag.Parse()

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if err := serve(ctx, runtimeConfig{
		Model:     *model,
		Cert:      *cert,
		Key:       *key,
		GRPCAddr:  *grpcAddr,
		CheckAddr: *checkAddr,
	}); err != nil {
		log.Fatal(err)
	}
}
