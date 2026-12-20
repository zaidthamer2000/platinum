// Platinum M50 IR bridge – REFERENCE FIRMWARE (protocol v1). NOT compiled or tested in the authoring environment.
// Target: ESP32 + NimBLE-Arduino 1.4.x + IRremoteESP8266.  IR LED on GPIO 4 via NPN transistor (see docs/HARDWARE_COMPATIBILITY.md).
// Wire protocol: see app/src/main/java/com/zaid/platinumm50remote/transport/BridgeProtocol.kt
#include <NimBLEDevice.h>
#include <IRremoteESP8266.h>
#include <IRsend.h>

static const uint8_t IR_PIN = 4;
static const char *SERVICE_UUID = "7b9a0001-5d3c-4f6e-9a0b-2c1d8e4f6a10";
static const char *COMMAND_UUID = "7b9a0002-5d3c-4f6e-9a0b-2c1d8e4f6a10";
static const char *STATUS_UUID  = "7b9a0003-5d3c-4f6e-9a0b-2c1d8e4f6a10";
static const char *INFO_UUID    = "7b9a0004-5d3c-4f6e-9a0b-2c1d8e4f6a10";

IRsend irsend(IR_PIN);
NimBLECharacteristic *statusChar;

static uint8_t rx[512];
static size_t rxLen = 0;

// repeat state (timing-critical part lives here, not on the phone)
static bool repeating = false;
static uint16_t repBuf[64], repCount = 0, repKHz = 38, repIntervalMs = 108;
static uint32_t lastRepeat = 0, repeatStart = 0;
static const uint32_t MAX_REPEAT_MS = 10000;   // failsafe: never repeat forever if the phone vanishes

static void ack(uint8_t type, uint8_t code) {
  uint8_t v[2] = { (uint8_t)(0x80 | type), code };
  statusChar->setValue(v, 2);
  statusChar->notify();
}

static void handleFrame(const uint8_t *f, size_t len) {
  if (f[0] != 0xA5 || f[1] != 1) { ack(f[2], 1); return; }
  uint8_t type = f[2];
  const uint8_t *b = f + 5;
  size_t n = len - 5;
  auto u16 = [&](size_t i) { return (uint16_t)(b[i] | (b[i + 1] << 8)); };

  if (type == 0x01 && n >= 4) {                       // SEND_RAW
    uint16_t hz = u16(0);
    size_t cnt = (n - 2) / 2;
    static uint16_t buf[200];
    for (size_t i = 0; i < cnt && i < 200; i++) buf[i] = u16(2 + i * 2);
    irsend.sendRaw(buf, cnt, hz / 1000);
    ack(type, 0);
  } else if (type == 0x03 && n >= 6) {                // START_REPEAT
    repKHz = u16(0) / 1000; repIntervalMs = u16(2);
    repCount = (n - 4) / 2; if (repCount > 64) repCount = 64;
    for (size_t i = 0; i < repCount; i++) repBuf[i] = u16(4 + i * 2);
    repeating = true; lastRepeat = millis(); repeatStart = lastRepeat;
    ack(type, 0);
  } else if (type == 0x04) {                          // STOP_REPEAT
    repeating = false; ack(type, 0);
  } else {
    ack(type, 2);                                     // malformed / unknown
  }
}

class CmdCb : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic *c) override {
    std::string v = c->getValue();
    if (rxLen + v.size() > sizeof(rx)) { rxLen = 0; return; }
    memcpy(rx + rxLen, v.data(), v.size()); rxLen += v.size();
    if (rxLen >= 5) {
      size_t total = 5 + (rx[3] | (rx[4] << 8));
      if (rxLen >= total) { handleFrame(rx, total); rxLen = 0; }
    }
  }
};

class SrvCb : public NimBLEServerCallbacks {
  void onDisconnect(NimBLEServer *s) override { repeating = false; rxLen = 0; NimBLEDevice::startAdvertising(); }  // safety: never keep repeating
};

void setup() {
  irsend.begin();
  NimBLEDevice::init("M50-IR-Bridge");
  NimBLEDevice::setMTU(247);
  NimBLEServer *srv = NimBLEDevice::createServer();
  srv->setCallbacks(new SrvCb());
  NimBLEService *svc = srv->createService(SERVICE_UUID);
  NimBLECharacteristic *cmd = svc->createCharacteristic(COMMAND_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
  cmd->setCallbacks(new CmdCb());
  statusChar = svc->createCharacteristic(STATUS_UUID, NIMBLE_PROPERTY::NOTIFY);
  NimBLECharacteristic *info = svc->createCharacteristic(INFO_UUID, NIMBLE_PROPERTY::READ);
  uint8_t infoVal[3] = { 1, 1, 0 };                   // protocol v1, firmware 1.0
  info->setValue(infoVal, 3);
  svc->start();
  NimBLEAdvertising *adv = NimBLEDevice::getAdvertising();
  adv->addServiceUUID(SERVICE_UUID);
  adv->start();
}

void loop() {
  if (repeating && millis() - repeatStart > MAX_REPEAT_MS) repeating = false;
  if (repeating && millis() - lastRepeat >= repIntervalMs) {
    lastRepeat = millis();
    irsend.sendRaw(repBuf, repCount, repKHz);
  }
  delay(1);
}
