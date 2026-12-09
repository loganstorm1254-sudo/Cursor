/*
 * Isaac eyes on ONE 128x64 SSD1306 OLED (both irises side by side).
 * ESP32: SDA=21, SCL=22, VCC=3V3, GND=GND
 * Libraries: Adafruit SSD1306, Adafruit GFX
 */

#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

static const int SCREEN_W = 128;
static const int SCREEN_H = 64;
static const int OLED_ADDR = 0x3C;
static const int IRIS_R = 14;
static const int PUPIL_R = 5;

Adafruit_SSD1306 display(SCREEN_W, SCREEN_H, &Wire, -1);

enum EyeMode : uint8_t { IDLE, BLINK };
EyeMode mode = IDLE;
uint32_t nextEventAt = 0;
uint8_t blinkAmount = 0;
int8_t blinkDir = 0;

static void scheduleNextEvent() {
  nextEventAt = millis() + 1800 + (esp_random() % 2800);
}

static void drawEyes(int ox, uint8_t lid) {
  display.clearDisplay();
  const int cy = SCREEN_H / 2;
  const int leftCx = 36 + ox;
  const int rightCx = 92 + ox;

  auto one = [&](int cx) {
    display.fillCircle(cx, cy, IRIS_R + 1, SSD1306_WHITE);
    display.fillCircle(cx, cy, IRIS_R, SSD1306_WHITE);
    display.fillCircle(cx, cy, PUPIL_R, SSD1306_BLACK);
    display.fillCircle(cx - 3, cy - 3, 1, SSD1306_WHITE);
  };
  one(leftCx);
  one(rightCx);

  if (lid > 0) {
    int openH = map(100 - lid, 0, 100, 2, IRIS_R * 2);
    int top = cy - openH / 2;
    int bot = cy + openH / 2;
    display.fillRect(0, 0, SCREEN_W, top, SSD1306_BLACK);
    display.fillRect(0, bot, SCREEN_W, SCREEN_H - bot, SSD1306_BLACK);
  }
  display.display();
}

void setup() {
  Serial.begin(115200);
  Wire.begin(21, 22);
  if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR)) {
    Serial.println("OLED not found");
    while (true) delay(1000);
  }
  scheduleNextEvent();
}

void loop() {
  uint32_t now = millis();
  if (mode == IDLE && now >= nextEventAt) {
    mode = BLINK;
    blinkAmount = 0;
    blinkDir = 1;
  }
  if (mode == BLINK) {
    static uint32_t last = 0;
    if (now - last >= 12) {
      last = now;
      blinkAmount = (uint8_t)constrain((int)blinkAmount + blinkDir * 8, 0, 100);
      if (blinkAmount >= 100) blinkDir = -1;
      if (blinkAmount == 0 && blinkDir < 0) {
        mode = IDLE;
        blinkDir = 0;
        scheduleNextEvent();
      }
    }
  }

  float t = (now % 4000) / 4000.0f;
  float s = 0.5f + 0.5f * sinf(t * 6.2831853f);
  display.ssd1306_command(SSD1306_SETCONTRAST);
  display.ssd1306_command((uint8_t)(0x40 + s * 0xBF));

  drawEyes(0, blinkAmount);
  delay(16);
}
