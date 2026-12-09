/*
 * Isaac (The Orville) — dual OLED eyes for ESP32
 *
 * Soft circular glowing irises, idle pulse, blink, rare glance.
 * Default wiring uses TWO I2C buses so both panels can stay at 0x3C.
 *
 * Left  OLED: SDA=21, SCL=22
 * Right OLED: SDA=25, SCL=26
 * Both: VCC=3V3, GND=GND
 *
 * Libraries: Adafruit SSD1306, Adafruit GFX
 */

#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

// --- config ---------------------------------------------------------------

// true  = two buses (both OLEDs at 0x3C) — recommended
// false = one bus; left 0x3C, right 0x3D (solder jumper on one module)
#define USE_DUAL_BUS true

static const int SCREEN_W = 128;
static const int SCREEN_H = 64;
static const int OLED_ADDR_LEFT = 0x3C;
static const int OLED_ADDR_RIGHT = 0x3C;  // change to 0x3D if USE_DUAL_BUS false

static const int PIN_SDA_L = 21;
static const int PIN_SCL_L = 22;
static const int PIN_SDA_R = 25;
static const int PIN_SCL_R = 26;

// Iris size in pixels (Isaac: large round lights)
static const int IRIS_R = 22;
static const int PUPIL_R = 8;  // darker centre for depth on mono OLED

// --- displays -------------------------------------------------------------

#if USE_DUAL_BUS
TwoWire I2C_L = TwoWire(0);
TwoWire I2C_R = TwoWire(1);
Adafruit_SSD1306 displayL(SCREEN_W, SCREEN_H, &I2C_L, -1);
Adafruit_SSD1306 displayR(SCREEN_W, SCREEN_H, &I2C_R, -1);
#else
Adafruit_SSD1306 displayL(SCREEN_W, SCREEN_H, &Wire, -1);
Adafruit_SSD1306 displayR(SCREEN_W, SCREEN_H, &Wire, -1);
#endif

// --- eye state ------------------------------------------------------------

enum EyeMode : uint8_t { IDLE, BLINK, GLANCE };

EyeMode mode = IDLE;
uint32_t modeUntil = 0;
uint32_t nextEventAt = 0;
int8_t glanceX = 0;       // pupil offset while glancing
int8_t targetGlanceX = 0;
uint8_t blinkAmount = 0;  // 0 open .. 100 fully closed
int8_t blinkDir = 0;      // +1 closing, -1 opening

static uint32_t randRange(uint32_t lo, uint32_t hi) {
  return lo + (esp_random() % (hi - lo + 1));
}

static void scheduleNextEvent() {
  // Mostly idle; blink often; glance rarely
  uint32_t roll = esp_random() % 100;
  uint32_t delayMs;
  if (roll < 70) {
    delayMs = randRange(1800, 4200);  // blink soon
  } else if (roll < 90) {
    delayMs = randRange(5000, 9000);  // longer idle
  } else {
    delayMs = randRange(3000, 6000);  // glance
  }
  nextEventAt = millis() + delayMs;
}

static void startBlink() {
  mode = BLINK;
  blinkAmount = 0;
  blinkDir = 1;
  modeUntil = 0;
}

static void startGlance() {
  mode = GLANCE;
  targetGlanceX = (esp_random() & 1) ? 10 : -10;
  glanceX = 0;
  modeUntil = millis() + randRange(900, 1600);
}

static void updateBlink() {
  // ~12 ms per step → ~0.25 s close, ~0.25 s open
  static uint32_t lastStep = 0;
  uint32_t now = millis();
  if (now - lastStep < 12) return;
  lastStep = now;

  blinkAmount = (uint8_t)constrain((int)blinkAmount + blinkDir * 8, 0, 100);
  if (blinkAmount >= 100) blinkDir = -1;
  if (blinkAmount == 0 && blinkDir < 0) {
    mode = IDLE;
    blinkDir = 0;
    scheduleNextEvent();
  }
}

static void updateGlance() {
  if (glanceX < targetGlanceX) glanceX++;
  else if (glanceX > targetGlanceX) glanceX--;

  if (millis() >= modeUntil) {
    if (targetGlanceX != 0) {
      targetGlanceX = 0;  // return to centre
      modeUntil = millis() + 500;
    } else if (glanceX == 0) {
      mode = IDLE;
      scheduleNextEvent();
    }
  }
}

// Soft glow: filled circle + slightly larger dim ring via nested fills
static void drawIsaacEye(Adafruit_SSD1306 &d, int cx, int cy, int ox, uint8_t lid) {
  d.clearDisplay();

  // Vertical squeeze for blink: lid 0..100 closes from top+bottom
  int openH = map(100 - lid, 0, 100, 2, IRIS_R * 2);
  int top = cy - openH / 2;
  int bot = cy + openH / 2;

  // Outer glow (slightly larger)
  d.fillCircle(cx + ox, cy, IRIS_R + 2, SSD1306_WHITE);
  // Main iris
  d.fillCircle(cx + ox, cy, IRIS_R, SSD1306_WHITE);
  // Inner depth (black pupil) — reads as “lit socket” on mono OLED
  d.fillCircle(cx + ox, cy, PUPIL_R, SSD1306_BLACK);
  // Tiny specular highlight
  d.fillCircle(cx + ox - 4, cy - 4, 2, SSD1306_WHITE);

  // Eyelid masks (black bars) for blink
  if (lid > 0) {
    d.fillRect(0, 0, SCREEN_W, top, SSD1306_BLACK);
    d.fillRect(0, bot, SCREEN_W, SCREEN_H - bot, SSD1306_BLACK);
  }

  d.display();
}

static void setContrastBoth(uint8_t c) {
  displayL.ssd1306_command(SSD1306_SETCONTRAST);
  displayL.ssd1306_command(c);
  displayR.ssd1306_command(SSD1306_SETCONTRAST);
  displayR.ssd1306_command(c);
}

static bool initDisplays() {
#if USE_DUAL_BUS
  I2C_L.begin(PIN_SDA_L, PIN_SCL_L, 400000);
  I2C_R.begin(PIN_SDA_R, PIN_SCL_R, 400000);
  bool okL = displayL.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR_LEFT);
  bool okR = displayR.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR_RIGHT);
#else
  Wire.begin(PIN_SDA_L, PIN_SCL_L);
  bool okL = displayL.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR_LEFT);
  bool okR = displayR.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR_RIGHT);
#endif
  if (!okL) Serial.println("Left OLED not found");
  if (!okR) Serial.println("Right OLED not found");
  return okL && okR;
}

void setup() {
  Serial.begin(115200);
  delay(200);
  Serial.println("Isaac eyes boot");

  if (!initDisplays()) {
    Serial.println("Check wiring / addresses. Halting.");
    while (true) delay(1000);
  }

  displayL.clearDisplay();
  displayR.clearDisplay();
  displayL.display();
  displayR.display();

  scheduleNextEvent();
  Serial.println("Isaac online.");
}

void loop() {
  uint32_t now = millis();

  if (mode == IDLE && now >= nextEventAt) {
    if ((esp_random() % 100) < 82) startBlink();
    else startGlance();
  }

  if (mode == BLINK) updateBlink();
  if (mode == GLANCE) updateGlance();

  // Idle “alive” pulse of brightness (Isaac’s lights are never flat)
  uint8_t contrast = 0xA0;
  if (mode == IDLE) {
    float t = (now % 4000) / 4000.0f;
    float s = 0.5f + 0.5f * sinf(t * 6.2831853f);
    contrast = (uint8_t)(0x40 + s * 0xBF);
  }
  setContrastBoth(contrast);

  const int cx = SCREEN_W / 2;
  const int cy = SCREEN_H / 2;
  drawIsaacEye(displayL, cx, cy, glanceX, blinkAmount);
  drawIsaacEye(displayR, cx, cy, glanceX, blinkAmount);

  delay(16);  // ~60 fps cap; OLEDs are slower in practice
}
