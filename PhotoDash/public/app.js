const pinInput = document.querySelector("#pin");
const linkInput = document.querySelector("#link");
const fileInput = document.querySelector("#files");
const picked = document.querySelector("#picked");
const send = document.querySelector("#send");
const progress = document.querySelector("#progress");
const status = document.querySelector("#status");

pinInput.value = localStorage.getItem("photobank-pin") || "";
linkInput.value = localStorage.getItem("photobank-link") || "";

fileInput.addEventListener("change", () => {
  const count = fileInput.files.length;
  picked.textContent = count ? `${count} selected` : "Nothing selected.";
});

send.addEventListener("click", upload);

async function upload() {
  const pin = pinInput.value.trim();
  const files = [...fileInput.files];
  if (pin.length < 4) return show("Enter the bank PIN.");
  if (!files.length) return show("Choose at least one photo or video.");
  localStorage.setItem("photobank-pin", pin);
  send.disabled = true;
  progress.style.width = "0%";
  try {
    const base = await bankUrl(pin, linkInput.value.trim());
    const health = await fetch(`${base}/health`).catch(() => null);
    if (!health || !health.ok) throw new Error("The bank link did not answer. Start Photo Bank, then paste the cloud link shown on the phone.");
    localStorage.setItem("photobank-link", base);
    linkInput.value = base;
    for (let index = 0; index < files.length; index += 1) {
      show(`Uploading ${index + 1} of ${files.length}`);
      await sendOne(base, pin, files[index], index, files.length);
    }
    progress.style.width = "100%";
    show(`Uploaded ${files.length} file(s). Check the bank phone.`);
  } catch (error) {
    const message = error && error.message === "Failed to fetch"
      ? "The bank link did not answer. Start Photo Bank, then paste the cloud link shown on the phone."
      : (error.message || "Upload failed.");
    show(message);
  } finally {
    send.disabled = false;
  }
}

async function bankUrl(pin, manual) {
  if (manual) return manual.replace(/\/$/, "");
  show("Finding the bank…");
  const found = await findBank(pin);
  if (!found) throw new Error("Photo Bank is offline. Start it, then paste the cloud link shown on the phone.");
  return found.replace(/\/$/, "");
}

async function sendOne(base, pin, file, index, total) {
  const response = await fetch(`${base}/upload`, {
    method: "POST",
    headers: {
      "X-PhotoBank-Pin": pin,
      "X-PhotoBank-Name": file.name,
      "Content-Type": file.type || "application/octet-stream",
    },
    body: file,
  });
  const text = await response.text();
  if (!response.ok) throw new Error(`${file.name} failed: ${text || response.status}`);
  progress.style.width = `${Math.round(((index + 1) / total) * 100)}%`;
}

function show(message) {
  status.textContent = message;
}

async function findBank(pin) {
  const topic = await topicFor(pin);
  const brokers = [
    "wss://broker.hivemq.com:8884/mqtt",
    "wss://broker.emqx.io:8084/mqtt",
  ];
  for (const broker of brokers) {
    try {
      const url = await readRetained(broker, topic);
      if (url) return url;
    } catch (_) {
      // Try the other public broker.
    }
  }
  return "";
}

async function topicFor(pin) {
  const bytes = new TextEncoder().encode(pin.trim());
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  const hex = [...new Uint8Array(digest)].map((value) => value.toString(16).padStart(2, "0")).join("");
  return `photobank/${hex.slice(0, 20)}`;
}

function readRetained(broker, topic) {
  return new Promise((resolve, reject) => {
    const socket = new WebSocket(broker, "mqtt");
    socket.binaryType = "arraybuffer";
    const timer = setTimeout(() => {
      socket.close();
      resolve("");
    }, 8000);
    socket.addEventListener("open", () => {
      socket.send(connectPacket());
    });
    socket.addEventListener("message", (event) => {
      const bytes = new Uint8Array(event.data);
      for (const packetBytes of splitPackets(bytes)) {
        const type = packetBytes[0] >> 4;
        if (type === 2) {
          socket.send(subscribePacket(topic));
        } else if (type === 3) {
          const payload = publishPayload(packetBytes);
          clearTimeout(timer);
          socket.close();
          try {
            const message = JSON.parse(payload);
            resolve(message.url || "");
          } catch (_) {
            resolve("");
          }
          return;
        }
      }
    });
    socket.addEventListener("error", () => {
      clearTimeout(timer);
      reject(new Error("broker"));
    });
  });
}

function connectPacket() {
  const id = `dash-${Math.random().toString(16).slice(2, 10)}`;
  const variable = [
    0, 4, 77, 81, 84, 84,
    4,
    2,
    0, 30,
    ...mqttString(id),
  ];
  return packet(0x10, variable);
}

function subscribePacket(topic) {
  return packet(0x82, [0, 1, ...mqttString(topic), 0]);
}

function splitPackets(bytes) {
  const packets = [];
  let offset = 0;
  while (offset < bytes.length) {
    let index = offset + 1;
    let multiplier = 1;
    let length = 0;
    while (index < bytes.length) {
      const encoded = bytes[index++];
      length += (encoded & 127) * multiplier;
      if ((encoded & 128) === 0) break;
      multiplier *= 128;
    }
    const end = index + length;
    if (end > bytes.length) break;
    packets.push(bytes.slice(offset, end));
    offset = end;
  }
  return packets;
}

function publishPayload(packetBytes) {
  let offset = 1;
  let multiplier = 1;
  let length = 0;
  while (true) {
    const encoded = packetBytes[offset++];
    length += (encoded & 127) * multiplier;
    if ((encoded & 128) === 0) break;
    multiplier *= 128;
  }
  const topicLength = (packetBytes[offset] << 8) | packetBytes[offset + 1];
  offset += 2 + topicLength;
  const qos = (packetBytes[0] >> 1) & 3;
  if (qos > 0) offset += 2;
  return new TextDecoder().decode(packetBytes.slice(offset));
}

function packet(header, body) {
  return Uint8Array.from([header, ...remainingLength(body.length), ...body]);
}

function remainingLength(length) {
  const bytes = [];
  do {
    let encoded = length % 128;
    length = Math.floor(length / 128);
    if (length > 0) encoded |= 128;
    bytes.push(encoded);
  } while (length > 0);
  return bytes;
}

function mqttString(value) {
  const bytes = [...new TextEncoder().encode(value)];
  return [bytes.length >> 8, bytes.length & 255, ...bytes];
}
