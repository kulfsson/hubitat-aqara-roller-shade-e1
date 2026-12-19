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
| Direction-aware 30% Step Up / Step Down | ✅ |
| Confirmed motor position tracking and movement timeout | ✅ |
| Position readback | ✅ |
| Dimmer apps: SwitchLevel / setLevel | ✅ |
| Physical-button position synchronization | ✅ |
| Immediate direction reversal | ✅ |
| Battery percentage | ✅ |
| Charging state | ✅ |
| Motor speed: Low / Medium / High | ✅ |
| Reverse motor direction | ✅ |
| Calibration status | ✅ |
| Optional periodic position polling | ✅ |
| Debug logging with automatic shutoff | ✅ |

## Dimmer Button Controller 3

Version 0.3.2 exposes the same shade as a dimmer through SwitchLevel while retaining
WindowShade behavior. Level 0 is closed; 100 is open. On opens fully; Off closes fully.

After updating, press Refresh on the device page to populate Level, then reopen
the app configuration and select the shade in its lights/dimmers selector.
For percentage presets, specify only Level; leave color temperature, hue and
saturation blank. Leave "until released" and duplicate-command options disabled.

- Transition duration is accepted for compatibility but does not change motor travel time.
- Continuous dimming (startLevelChange/stopLevelChange) is not implemented.
- Step brightening skips fully closed/off shades; use On or a fixed percentage preset.
- Step dimming bottoms out at 1%; use Off or a 0% preset for full closing.
- Rapid step presses can use stale Level values while the motor is moving.
- Level mirrors Position, including its +/-1% target normalization and reporting delays.

Tested with an original Philips Hue RWL021 through Dimmer Button Controller 3:
20% and 30% presets, closing, and matching Level/Position after physical movement
and Refresh. This test did not verify automatic synchronization after manual movement.

## Hue remote directional stepping (v0.3.4)

For an original Philips Hue RWL021 remote paired directly to Hubitat, configure your button rules to call these custom commands on the E1 device:

- **Button 2 (Up):** `stepUp()`
- **Button 3 (Down):** `stepDown()`

The steps use **0 → 30 → 60 → 90 → 100%** (reversing for Down). Each action requests two consistent motor-position reads before issuing a target. If the E1 doesn't reply consistently or the requested direction is unsafe, the step is skipped rather than guessing. Check `stepStatus` when diagnosing skips. The E1 may naturally report 59% or 61% for a requested 60%; these are treated as the 60% stepping boundary.

Unlike the earlier button-rule approach, do **not** use a separate `Refresh Position` → `positionReport` → `setPosition` chain to calculate directional steps. The driver owns direction validation. Existing absolute-position automations can continue using `setPosition()`, Open, Close, `setLevel()`, or `on()`/`off()`.

The `confirmedPosition` and `confirmedPositionAt` attributes reflect validated raw motor replies, separate from any commanded target and from normalized display `position`. The move watchdog requests a final position read after 25 seconds and clears the moving state within another 3 seconds if no completion report arrives.

**Limit:** Zigbee read replies are not individually correlated to their requests in this driver. Two consistent replies are a best-effort guard, not proof the motor has settled.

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

## Position-only refresh and confirmation events (v0.3.3)

**Refresh Position** sends only a position read (`0x000D/0x0055`), without polling battery or other diagnostics. Each valid reply updates the existing `position` and `level` attributes, then emits a **`positionReport`** event with the normalized percentage, including when the percentage has not changed. This event is explicitly marked as a state change so automations can react to each successful reply.

`positionReport` confirms that a position reply was received; it does not, by itself, mean the motor moved.

## Advanced commands

- **Set Motor Speed** — Low, Medium or High.
- **Set Reverse Direction** — Normal or Reversed.
- **Refresh Advanced** — reads battery, direction, calibration, speed and charging state.
- **Refresh Position** — reads position only and emits a `positionReport` event on every valid reply.
- **Step Up / Step Down** — validated direction-aware 30% stepping for button rules.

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
