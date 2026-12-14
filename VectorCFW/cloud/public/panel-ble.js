// Same Bluetooth path vector-web-setup uses to move Vector from ###### to the PIN.
const VECTOR_SERVICE = 0xfee3;
const READ_CHAR = "7d2a4bda-d29b-4152-b725-2491478c5cd7";
const WRITE_CHAR = "30619f2d-0f54-41bd-a65a-7588d8c85b45";
const MAX_PACKET = 20;

const MSG_START = 0b10;
const MSG_CONTINUE = 0b00;
const MSG_END = 0b01;
const MSG_SOLO = 0b11;

function headerByte(multipart, size) {
  return ((multipart << 6) | (size & 0x3f)) & 0xff;
}

function multipartBits(header) {
  return (header >> 6) & 0xff;
}

function packetSize(header) {
  return header & 0x3f;
}

function frameMessage(bytes) {
  const packets = [];
  if (bytes.length < MAX_PACKET) {
    packets.push(Uint8Array.from([headerByte(MSG_SOLO, bytes.length), ...bytes]));
    return packets;
  }
  let remaining = bytes.length;
  while (remaining > 0) {
    const offset = bytes.length - remaining;
    if (remaining === bytes.length) {
      const size = MAX_PACKET - 1;
      packets.push(Uint8Array.from([headerByte(MSG_START, size), ...bytes.slice(offset, offset + size)]));
      remaining -= size;
    } else if (remaining < MAX_PACKET) {
      packets.push(Uint8Array.from([headerByte(MSG_END, remaining), ...bytes.slice(offset, offset + remaining)]));
      remaining = 0;
    } else {
      const size = MAX_PACKET - 1;
      packets.push(Uint8Array.from([headerByte(MSG_CONTINUE, size), ...bytes.slice(offset, offset + size)]));
      remaining -= size;
    }
  }
  return packets;
}

function connResponse(publicKey) {
  // ExternalComms tag 0x04, RtsConnection_5 tag 0x05, RtsConnResponse tag 0x02,
  // FirstTimePair 0x00, then the 32-byte client public key.
  return Uint8Array.from([0x04, 0x05, 0x02, 0x00, ...publicKey]);
}

function handshake(version) {
  return Uint8Array.from([1, version & 0xff, (version >> 8) & 0xff, (version >> 16) & 0xff, (version >> 24) & 0xff]);
}

class PanelBluetooth {
  constructor(onStatus) {
    this.onStatus = onStatus;
    this.device = null;
    this.writeChar = null;
    this.queue = [];
    this.writeReady = true;
    this.rxState = MSG_START;
    this.rx = [];
    this.timer = setInterval(() => this.flush(), 70);
    this.pinVisible = false;
  }

  status(text) {
    if (this.onStatus) this.onStatus(text, this.pinVisible);
  }

  async connect() {
    if (!navigator.bluetooth) {
      throw new Error("This browser cannot use Bluetooth. Open the panel in Chrome or Edge.");
    }
    this.status("Choose Vector in the Bluetooth list…");
    const device = await navigator.bluetooth.requestDevice({
      filters: [{ services: [VECTOR_SERVICE] }],
      optionalServices: [],
    });
    this.device = device;
    device.addEventListener("gattserverdisconnected", () => {
      this.pinVisible = false;
      this.status("Bluetooth disconnected. Connect again so the PIN can show.");
    });
    this.status("Connecting to Vector over Bluetooth…");
    const server = await device.gatt.connect();
    const service = await server.getPrimaryService(VECTOR_SERVICE);
    const readChar = await service.getCharacteristic(READ_CHAR);
    const writeChar = await service.getCharacteristic(WRITE_CHAR);
    this.writeChar = readChar;
    await writeChar.startNotifications();
    writeChar.addEventListener("characteristicvaluechanged", (event) => {
      this.receivePacket(Array.from(new Uint8Array(event.target.value.buffer)));
    });
    this.status("Bluetooth connected. Waiting for Vector to show the PIN…");
  }

  receivePacket(buffer) {
    if (buffer.length < 1) return;
    const header = buffer[0];
    const size = packetSize(header);
    const kind = multipartBits(header);
    if (size !== buffer.length - 1) return;
    if (kind === MSG_SOLO) {
      this.handleMessage(buffer.slice(1));
      this.rxState = MSG_START;
      return;
    }
    if (kind === MSG_START) {
      this.rx = buffer.slice(1);
      this.rxState = MSG_CONTINUE;
      return;
    }
    if (kind === MSG_CONTINUE && this.rxState === MSG_CONTINUE) {
      this.rx = this.rx.concat(buffer.slice(1));
      return;
    }
    if (kind === MSG_END && this.rxState === MSG_CONTINUE) {
      this.rx = this.rx.concat(buffer.slice(1));
      this.handleMessage(this.rx);
      this.rx = [];
      this.rxState = MSG_START;
    }
  }

  handleMessage(data) {
    if (data.length === 5 && data[0] === 1) {
      const version = data[1] | (data[2] << 8) | (data[3] << 16) | (data[4] << 24);
      this.send(handshake(version || 5));
      this.status("Bluetooth handshake done. Asking Vector to unblur the PIN…");
      return;
    }
    // Conn request: 04 05 01 plus the robot public key.
    if (data.length >= 35 && data[0] === 0x04 && data[1] === 0x05 && data[2] === 0x01) {
      const publicKey = new Uint8Array(32);
      crypto.getRandomValues(publicKey);
      this.send(connResponse(publicKey));
      return;
    }
    // Nonce arrives after Vector generates the PIN and draws it.
    if (data.length >= 3 && data[0] === 0x04 && data[1] === 0x05 && data[2] === 0x03) {
      this.pinVisible = true;
      this.status("PIN is showing on the face. Type that code.");
    }
  }

  send(bytes) {
    for (const packet of frameMessage(Array.from(bytes))) this.queue.push(packet);
    this.flush();
  }

  flush() {
    if (!this.writeReady || !this.writeChar || this.queue.length === 0) return;
    const packet = this.queue.shift();
    this.writeReady = false;
    this.writeChar.writeValue(packet).then(
      () => { this.writeReady = true; },
      () => { this.writeReady = true; },
    );
  }
}

window.PanelBluetooth = PanelBluetooth;
window.PanelBleFrame = { frameMessage, connResponse, handshake };
