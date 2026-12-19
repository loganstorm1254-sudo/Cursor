package main

import (
	"bytes"
	"testing"
)

func oggPage(payloads ...[]byte) []byte {
	var segs []byte
	var body []byte
	for _, p := range payloads {
		for len(p) >= 255 {
			segs = append(segs, 255)
			body = append(body, p[:255]...)
			p = p[255:]
		}
		segs = append(segs, byte(len(p)))
		body = append(body, p...)
	}
	page := make([]byte, 27+len(segs)+len(body))
	copy(page, "OggS")
	page[26] = byte(len(segs))
	copy(page[27:], segs)
	copy(page[27+len(segs):], body)
	return page
}

func TestOggDemuxSplitsPackets(t *testing.T) {
	page := oggPage([]byte("OpusHead"), []byte("audio"))
	var d oggDemux
	first, err := d.Push(page[:10])
	if err != nil || len(first) != 0 {
		t.Fatalf("partial page returned %v %v", first, err)
	}
	pkts, err := d.Push(page[10:])
	if err != nil {
		t.Fatal(err)
	}
	if len(pkts) != 2 || string(pkts[0]) != "OpusHead" || string(pkts[1]) != "audio" {
		t.Fatalf("packets %#v", pkts)
	}
}

func TestOggDemuxContinuesALongPacket(t *testing.T) {
	payload := bytes.Repeat([]byte{'a'}, 260)
	page := oggPage(payload)
	var d oggDemux
	pkts, err := d.Push(page)
	if err != nil {
		t.Fatal(err)
	}
	if len(pkts) != 1 || !bytes.Equal(pkts[0], payload) {
		t.Fatalf("len %d", len(pkts))
	}
}
