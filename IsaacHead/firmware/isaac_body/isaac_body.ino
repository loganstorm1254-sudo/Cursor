/*
 * Isaac body bridge — phone face drives ESP32 servos over Wi‑Fi.
 *
 * SoftAP:  SSID Isaac-Head  /  pass kaylon1
 * Face:    http://192.168.4.1/
 * Socket:  ws://192.168.4.1/ws
 *
 * Libraries (Library Manager):
 *   - WebSockets by Markus Sattler
 *   - ESP32Servo
 *   - ArduinoJson (v6 or v7)
 *
 * Servos: yaw=GPIO18, pitch=GPIO19, external 5V + common GND.
 */

#include <WiFi.h>
#include <WebServer.h>
#include <WebSocketsServer.h>
#include <ESP32Servo.h>
#include <ArduinoJson.h>
#include "www_index.h"

// --- Wi‑Fi ---------------------------------------------------------------
// SoftAP is default. For home Wi‑Fi instead, set USE_STA 1 and fill SSID.
#define USE_STA 0
static const char *STA_SSID = "YOUR_WIFI";
static const char *STA_PASS = "YOUR_PASSWORD";
static const char *AP_SSID = "Isaac-Head";
static const char *AP_PASS = "kaylon1";

// --- Servos --------------------------------------------------------------
static const int PIN_YAW = 18;
static const int PIN_PITCH = 19;
static const int YAW_CENTER = 90;
static const int PITCH_CENTER = 90;

WebServer server(80);
WebSocketsServer webSocket(81);  // face connects to ws://HOST:81/

Servo servoYaw;
Servo servoPitch;

int curYaw = 0;    // logical degrees −90…90
int curPitch = 0;  // logical −45…45
uint32_t animUntil = 0;
int animMode = 0;  // 0 none, 1 nod, 2 shake
uint32_t animT0 = 0;

static int clampi(int v, int lo, int hi) {
  return v < lo ? lo : (v > hi ? hi : v);
}

static void applyServos() {
  int yawPulse = clampi(YAW_CENTER + curYaw, 0, 180);
  int pitchPulse = clampi(PITCH_CENTER + curPitch, 0, 180);
  servoYaw.write(yawPulse);
  servoPitch.write(pitchPulse);
}

static void setLook(int yaw, int pitch) {
  curYaw = clampi(yaw, -90, 90);
  curPitch = clampi(pitch, -45, 45);
  applyServos();
}

static String statusJson(const char *t, const char *extraKey = nullptr,
                         const char *extraVal = nullptr) {
  String s = "{";
  s += "\"t\":\"";
  s += t;
  s += "\",\"yaw\":";
  s += curYaw;
  s += ",\"pitch\":";
  s += curPitch;
  if (extraKey && extraVal) {
    s += ",\"";
    s += extraKey;
    s += "\":\"";
    s += extraVal;
    s += "\"";
  }
  if (strcmp(t, "hello") == 0) {
    s += ",\"fw\":\"isaac_body/1\"";
  }
  s += "}";
  return s;
}

static void broadcast(const String &s) { webSocket.broadcastTXT(s); }

static void handleCommand(uint8_t client, JsonDocument &doc) {
  const char *t = doc["t"] | "";
  if (strcmp(t, "ping") == 0) {
    String p = "{\"t\":\"pong\",\"ms\":";
    p += millis();
    p += "}";
    webSocket.sendTXT(client, p);
    return;
  }
  if (strcmp(t, "look") == 0 || strcmp(t, "pose") == 0) {
    animMode = 0;
    setLook(doc["yaw"] | curYaw, doc["pitch"] | curPitch);
    webSocket.sendTXT(client, statusJson("ack", "t0", t));
    return;
  }
  if (strcmp(t, "center") == 0) {
    animMode = 0;
    setLook(0, 0);
    webSocket.sendTXT(client, statusJson("ack", "t0", t));
    return;
  }
  if (strcmp(t, "nod") == 0) {
    animMode = 1;
    animT0 = millis();
    animUntil = animT0 + 900;
    webSocket.sendTXT(client, statusJson("ack", "t0", t));
    return;
  }
  if (strcmp(t, "shake") == 0) {
    animMode = 2;
    animT0 = millis();
    animUntil = animT0 + 900;
    webSocket.sendTXT(client, statusJson("ack", "t0", t));
    return;
  }
  if (strcmp(t, "aux") == 0) {
    // Hook for LEDs / relays later: id + v
    webSocket.sendTXT(client, statusJson("ack", "t0", "aux"));
    return;
  }
  webSocket.sendTXT(client, "{\"t\":\"err\",\"msg\":\"unknown t\"}");
}

static void onWsEvent(uint8_t num, WStype_t type, uint8_t *payload, size_t len) {
  switch (type) {
    case WStype_CONNECTED:
      webSocket.sendTXT(num, statusJson("hello"));
      break;
    case WStype_TEXT: {
      StaticJsonDocument<256> doc;
      DeserializationError err = deserializeJson(doc, payload, len);
      if (err) {
        webSocket.sendTXT(num, "{\"t\":\"err\",\"msg\":\"bad json\"}");
        return;
      }
      handleCommand(num, doc);
      break;
    }
    default:
      break;
  }
}

static void handleRoot() {
  server.send_P(200, "text/html", INDEX_HTML);
}

static void handleWsUpgradeHint() {
  // WebSocketsServer listens on 81; keep a clear error on HTTP /ws
  server.send(426, "text/plain", "Use WebSocket on port 81: ws://HOST:81/");
}

void setup() {
  Serial.begin(115200);
  delay(200);

  ESP32PWM::allocateTimer(0);
  ESP32PWM::allocateTimer(1);
  servoYaw.setPeriodHertz(50);
  servoPitch.setPeriodHertz(50);
  servoYaw.attach(PIN_YAW, 500, 2400);
  servoPitch.attach(PIN_PITCH, 500, 2400);
  setLook(0, 0);

#if USE_STA
  WiFi.mode(WIFI_STA);
  WiFi.begin(STA_SSID, STA_PASS);
  Serial.print("STA connecting");
  while (WiFi.status() != WL_CONNECTED) {
    delay(400);
    Serial.print(".");
  }
  Serial.println();
  Serial.print("Isaac IP ");
  Serial.println(WiFi.localIP());
#else
  WiFi.mode(WIFI_AP);
  WiFi.softAP(AP_SSID, AP_PASS);
  Serial.print("SoftAP ");
  Serial.print(AP_SSID);
  Serial.print("  http://");
  Serial.println(WiFi.softAPIP());
#endif

  server.on("/", handleRoot);
  server.on("/ws", handleWsUpgradeHint);
  server.begin();

  webSocket.begin();
  webSocket.onEvent(onWsEvent);

  Serial.println("Isaac body ready");
}

void loop() {
  server.handleClient();
  webSocket.loop();

  if (animMode && millis() < animUntil) {
    float u = (millis() - animT0) / 900.0f;
    if (animMode == 1) {
      // nod: pitch sine
      setLook(0, (int)(18.0f * sinf(u * 6.2831853f)));
    } else if (animMode == 2) {
      setLook((int)(22.0f * sinf(u * 6.2831853f * 2)), 0);
    }
  } else if (animMode) {
    animMode = 0;
    setLook(0, 0);
  }
}
