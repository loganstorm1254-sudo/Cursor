package main

import "fmt"

// oggDemux pulls Opus packets out of a byte stream that may arrive in pieces.
// Pages follow the Ogg spec: a 255-byte segment continues the current packet.
type oggDemux struct {
	buf    []byte
	packet []byte
}

func (o *oggDemux) Push(data []byte) ([][]byte, error) {
	if len(data) == 0 {
		return nil, nil
	}
	o.buf = append(o.buf, data...)
	var packets [][]byte
	for {
		if len(o.buf) < 27 {
			return packets, nil
		}
		if string(o.buf[:4]) != "OggS" {
			return packets, fmt.Errorf("ogg stream is not aligned")
		}
		nseg := int(o.buf[26])
		header := 27 + nseg
		if len(o.buf) < header {
			return packets, nil
		}
		body := 0
		for _, s := range o.buf[27:header] {
			body += int(s)
		}
		if len(o.buf) < header+body {
			return packets, nil
		}
		payload := o.buf[header : header+body]
		segs := append([]byte(nil), o.buf[27:header]...)
		o.buf = o.buf[header+body:]
		off := 0
		for _, s := range segs {
			o.packet = append(o.packet, payload[off:off+int(s)]...)
			off += int(s)
			if s < 255 {
				pkt := o.packet
				o.packet = nil
				if len(pkt) > 0 {
					packets = append(packets, pkt)
				}
			}
		}
	}
}
