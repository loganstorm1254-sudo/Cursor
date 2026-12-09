/*
 * Quick I2C scanner for ESP32 — find your OLED address(es).
 * Default bus: SDA=21, SCL=22. Change pins if needed.
 */
#include <Wire.h>

void setup() {
  Serial.begin(115200);
  delay(500);
  Wire.begin(21, 22);
  Serial.println("I2C scan SDA=21 SCL=22");
}

void loop() {
  uint8_t found = 0;
  for (uint8_t addr = 1; addr < 127; addr++) {
    Wire.beginTransmission(addr);
    if (Wire.endTransmission() == 0) {
      Serial.printf("  device at 0x%02X\n", addr);
      found++;
    }
  }
  if (!found) Serial.println("  none — check wiring / 3V3");
  Serial.println("---");
  delay(3000);
}
