# [RELEASE] Aqara Roller Shade Driver E1 — lumi.curtain.acn002

I've published a dedicated Hubitat driver for the **Aqara Roller Shade Driver E1**
(`lumi.curtain.acn002` / `ZNJLBL01LM`).

The driver was developed and tested against the actual Roller Shade Driver E1,
rather than treating it as one of Aqara's older curtain motors.

## Features

- Open / Close / Stop
- Set Position 0–100%
- Position readback
- Battery percentage
- Charging state
- Calibration status
- Motor speed: Low / Medium / High
- Reverse direction
- Immediate direction reversal
- Physical-button position synchronization
- Optional periodic position polling

One interesting E1 behavior is that it does not reliably push an authoritative
position after physical-button operation. The driver therefore uses normal
Zigbee/ZDO activity as an opportunity to actively read the device's actual
position. On my device this normally updates Hubitat within roughly a minute,
without continuous polling.

GitHub:

https://github.com/kulfsson/hubitat-aqara-roller-shade-e1

Direct driver:

https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/drivers/aqara-roller-shade-e1.groovy

HPM manifest:

https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/packageManifest.json

I'd especially welcome reports from anyone using a different E1 firmware build.
