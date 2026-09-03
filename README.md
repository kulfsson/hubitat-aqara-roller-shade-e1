# Aqara Roller Shade Driver E1 for Hubitat

A dedicated Hubitat Elevation driver for the **Aqara Roller Shade Driver E1**
(`lumi.curtain.acn002` / `ZNJLBL01LM`).

> Hubitat driver for the Aqara Roller Shade Driver E1 (lumi.curtain.acn002), with percentage control, battery reporting and physical-button position synchronization.

## Why this driver?

The Roller Shade Driver E1 is not the same device as Aqara's older curtain
motors or the Curtain Driver E1. Older Hubitat drivers can identify it
incorrectly or use commands that the Roller Shade Driver E1 does not respond
to correctly.

This driver was developed and tested against a genuine
`lumi.curtain.acn002` device and uses the E1-specific Zigbee behavior verified
on real hardware.

## Features

| Feature | Status |
| --- | --- |
| Open / Close | ✅ |
| Stop | ✅ |
| Set Position 0–100% | ✅ |
| Position readback | ✅ |
| Physical-button position synchronization | ✅ |
| Immediate direction reversal | ✅ |
| Battery percentage | ✅ |
| Charging state | ✅ |
| Motor speed: Low / Medium / High | ✅ |
| Reverse motor direction | ✅ |
| Calibration status | ✅ |
| Optional periodic position polling | ✅ |
| Debug logging with automatic shutoff | ✅ |

## Physical-button synchronization

The E1 does **not reliably send an authoritative shade-position report** when
its physical buttons are used.

Instead, the driver watches the E1's normal Zigbee/ZDO activity and uses that
as an opportunity to actively read the actual position from Analog Output
cluster `0x000D`, attribute `0x0055`.

In testing, this normally caused Hubitat to catch up with a manual position
change within roughly a minute without continuous fixed polling.

Recommended settings:

- **Sync position on device Zigbee activity:** On
- **Periodic position polling:** Off

If you require guaranteed passive synchronization on a particular Zigbee
network, optional 1/5/15/30-minute polling is available.

## Installation

### Manual installation

1. In Hubitat, open **Drivers Code**.
2. Choose **New Driver**.
3. Paste the contents of
   [`drivers/aqara-roller-shade-e1.groovy`](https://github.com/kulfsson/hubitat-aqara-roller-shade-e1/blob/main/drivers/aqara-roller-shade-e1.groovy).
4. Save the driver.
5. Pair the Aqara Roller Shade Driver E1, or select this driver for an
   existing device.
6. Open the device page and press **Configure**, then **Refresh**.

The driver includes an `importUrl`, so subsequent updates can be imported
directly from the stable `main` branch.

### Hubitat Package Manager

An HPM manifest is included in this repository. Until this repository is
listed in HPM's community catalog, it can be installed using **Install from a
URL** with:

`https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/packageManifest.json`

## Preferences

- **Invert position mapping** — use only if 0% and 100% are backwards for your installation.
- **Read actual position before Hubitat movement commands** — recommended.
- **Sync position on device Zigbee activity** — recommended.
- **Periodic position polling** — optional; Off by default to reduce battery use.
- **Info/debug logging** — debug logging automatically switches off after 60 minutes.

## Advanced commands

- **Set Motor Speed** — Low, Medium or High.
- **Set Reverse Direction** — Normal or Reversed.
- **Refresh Advanced** — reads battery, direction, calibration, speed and charging state.

## Tested device

- Manufacturer: `LUMI`
- Model: `lumi.curtain.acn002`
- Product: Aqara Roller Shade Driver E1 / `ZNJLBL01LM`
- Tested firmware build: `00000E20`

Other firmware versions may behave differently. Reports from additional
firmware versions are welcome.

## Important model distinction

This driver is specifically for the **Aqara Roller Shade Driver E1**.

It is not intended for:

- Aqara Curtain Driver E1
- Aqara Curtain Controller B1
- older `lumi.curtain` variants

## Credits

This project retains attribution to **Markus Liljergren** and his
`Zigbee - Aqara Smart Curtain Motor` Hubitat driver, which was released under
GPLv3-or-later and provided useful prior Hubitat/Aqara implementation patterns.

That earlier driver also credits work by **shin4299**.

The E1-specific implementation in this repository was substantially reworked
and tested against the actual Roller Shade Driver E1.

## License

GNU General Public License v3.0 or later. See [LICENSE](LICENSE).
