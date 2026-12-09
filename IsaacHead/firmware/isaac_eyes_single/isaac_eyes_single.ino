/*
 * Isaac eyes on ONE 128x64 SSD1306 OLED — two solid discs side by side.
 * ESP32: SDA=21, SCL=22, VCC=3V3, GND=GND
 * Libraries: Adafruit SSD1306, Adafruit GFX
 *
 * Match the show: filled circles only (no pupils). Tint blue with gel.
 */

#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

static const int SCREEN_W = 128;
static const int SCREEN_H = 64;
static const int OLED_ADDR = 0x3C;
static const int IRIS_R = 16;

Adafruit_SSD1306 display(SCREEN_W, SCREEN_H, &Wire, -1);

void setup() {
  Serial.begin(115200);
  Wire.begin(21, 22);
  if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR)) {
    Serial.println("OLED not found");
    while (true) delay(1000);
  }
  display.clearDisplay();
  // Two solid discs — Isaac has no pupils
  display.fillCircle(40, 32, IRIS_R + 2, SSD1306_WHITE);
  display.fillCircle(40, 32, IRIS_R, SSD1306_WHITE);
  display.fillCircle(88, 32, IRIS_R + 2, SSD1306_WHITE);
  display.fillCircle(88, 32, IRIS_R, SSD1306_WHITE);
  display.display();
  display.ssd1306_command(SSD1306_SETCONTRAST);
  display.ssd1306_command(0xFF);
}

void loop() {
  // Subtle shimmer only
  uint32_t now = millis();
  float t = (now % 6000) / 6000.0f;
  float s = 0.5f + 0.5f * sinf(t * 6.2831853f);
  display.ssd1306_command(SSD1306_SETCONTRAST);
  display.ssd1306_command((uint8_t)(0xD0 + s * 0x2F));
  delay(40);
}
