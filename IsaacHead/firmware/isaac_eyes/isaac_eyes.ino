/*
 * Isaac (The Orville) — dual OLED eyes for ESP32
 *
 * Exact show look: solid filled circular discs, nearly steady glow,
 * rare soft intensity flicker. No pupils, no cartoon blinks.
 *
 * Left  OLED: SDA=21, SCL=22
 * Right OLED: SDA=25, SCL=26
 * Both: VCC=3V3, GND=GND
 *
 * Tint mono OLEDs cyan/blue with gel or sweet wrapper over circular
 * cutouts so the discs read as Isaac's eye colour.
 *
 * Libraries: Adafruit SSD1306, Adafruit GFX
 */

#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

// true  = two buses (both OLEDs at 0x3C) — recommended
// false = one bus; left 0x3C, right 0x3D (solder jumper on one module)
#define USE_DUAL_BUS true

static const int SCREEN_W = 128;
static const int SCREEN_H = 64;
static const int OLED_ADDR_LEFT = 0x3C;
static const int OLED_ADDR_RIGHT = 0x3C;

static const int PIN_SDA_L = 21;
static const int PIN_SCL_L = 22;
static const int PIN_SDA_R = 25;
static const int PIN_SCL_R = 26;

// Solid disc radius — large filled circles like the reference
static const int IRIS_R = 26;

#if USE_DUAL_BUS
TwoWire I2C_L = TwoWire(0);
TwoWire I2C_R = TwoWire(1);
Adafruit_SSD1306 displayL(SCREEN_W, SCREEN_H, &I2C_L, -1);
Adafruit_SSD1306 displayR(SCREEN_W, SCREEN_H, &I2C_R, -1);
#else
Adafruit_SSD1306 displayL(SCREEN_W, SCREEN_H, &Wire, -1);
Adafruit_SSD1306 displayR(SCREEN_W, SCREEN_H, &Wire, -1);
#endif

enum EyeMode : uint8_t { IDLE, FLICKER };
EyeMode mode = IDLE;
uint32_t nextEventAt = 0;
uint8_t flickerAmount = 0;
int8_t flickerDir = 0;

static uint32_t randRange(uint32_t lo, uint32_t hi) {
  return lo + (esp_random() % (hi - lo + 1));
}

static void scheduleNextEvent() {
  nextEventAt = millis() + randRange(10000, 22000);
}

static void drawSolidDisc(Adafruit_SSD1306 &d) {
  d.clearDisplay();
  const int cx = SCREEN_W / 2;
  const int cy = SCREEN_H / 2;
  // Soft bloom ring + solid disc (Isaac has no pupils)
  d.fillCircle(cx, cy, IRIS_R + 3, SSD1306_WHITE);
  d.fillCircle(cx, cy, IRIS_R, SSD1306_WHITE);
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

  drawSolidDisc(displayL);
  drawSolidDisc(displayR);
  setContrastBoth(0xFF);
  scheduleNextEvent();
  Serial.println("Isaac online.");
}

void loop() {
  uint32_t now = millis();

  if (mode == IDLE && now >= nextEventAt) {
    mode = FLICKER;
    flickerAmount = 0;
    flickerDir = 1;
  }

  if (mode == FLICKER) {
    static uint32_t lastStep = 0;
    if (now - lastStep >= 14) {
      lastStep = now;
      flickerAmount = (uint8_t)constrain((int)flickerAmount + flickerDir * 10, 0, 100);
      if (flickerAmount >= 100) flickerDir = -1;
      if (flickerAmount == 0 && flickerDir < 0) {
        mode = IDLE;
        flickerDir = 0;
        scheduleNextEvent();
      }
    }
  }

  uint8_t contrast = 0xFF;
  if (mode == IDLE) {
    float t = (now % 7000) / 7000.0f;
    float s = 0.5f + 0.5f * sinf(t * 6.2831853f);
    contrast = (uint8_t)(0xE0 + s * 0x1F);  // almost steady
  } else {
    contrast = (uint8_t)map(flickerAmount, 0, 100, 0xFF, 0x28);
  }
  setContrastBoth(contrast);

  delay(20);
}
