# Changelog

All notable public changes to this project will be documented here.

The project uses semantic versioning for public releases.

## [0.3.4] - 2026-12-19

### Added

- Direction-aware `stepUp()` and `stepDown()` commands for Hue remote button rules, using a 0/30/60/90/100% position grid.
- Two motor-position reads with consistency checks before sending a directional step. Steps skip when readings conflict, time out, or a safe direction cannot be established.
- Separate `confirmedPosition` and `confirmedPositionAt` attributes from raw, validated E1 position replies; these are not assumed target positions.
- `stepStatus` diagnostics showing step verification, skips and successful commands.

### Fixed

- Bound stale `running=true` movement state with a 25-second watchdog, a fresh read, and a 3-second final timeout.
- Stop inferring ongoing motor movement from a single position change.
- Avoid a wrong-direction step from an earlier cached position; check the directional target against verified motor readings and stop when later readings contradict a directional move.

### Compatibility and testing

- Keep ordinary `setPosition()`, Open/Close, SwitchLevel, `Refresh Position`, `positionReport`, and `Refresh Advanced` behavior.
- User-tested on `lumi.curtain.acn002` (Hubitat device 97) with Hue button 2 Up/button 3 Down, idle `running=false`, and physical-button movement followed by a Hue step.
- Zigbee replies are not individually correlated to read requests; two consistent replies reduce but cannot eliminate stale-read risk. Unusual delayed replies and rapid presses have not been exhaustively tested.

## [0.3.3] - 2026-12-07

### Added

- Exposed **Refresh Position** as a custom Hubitat command, reading only the E1 position (`000D/0055`) without requesting battery status.
- Added a `positionReport` event after the existing `position` and `level` updates on **every valid E1 position response**, even when the normalized percentage is unchanged (`isStateChange: true`).

### Validated

- Two consecutive position-only refreshes at unchanged 30% produced two `positionReport` events.
- At 60%, observed `position` then `level` then `positionReport`, followed by `running` and `windowShade` events.
- Existing WindowShade and SwitchLevel behavior preserved.

## [0.3.2] - 2026-11-01

### Added

- SwitchLevel capability for dimmer applications, including Dimmer Button Controller 3.
- setLevel(level, duration) delegates to existing position control; duration is accepted but ignored.
- Level mirrors the normalized reported position, including physical movement once read back.
- Existing WindowShade, Switch, calibration and direction behavior is preserved.

### Validation and limitations

- Tested on the original Philips Hue RWL021 remote through Dimmer Button Controller 3: 20% and 30% presets and closing.
- Confirmed Level and Position both read 44% after physical movement and Refresh.
- Continuous dimming is not implemented. Automatic synchronization after physical movement was not verified in this test.
- Dimmer Button Controller step dimming skips closed/off devices and bottoms out at 1%; use On/a preset to open and Off/0% to close.

## [0.3.1] - 2026-09-14

Previously tested on the hub; included in this public update.

### Fixed

- Normalize position reports within +/-1% of the requested target and retain that normalization across refreshes.
- Clear remembered normalization when a reported manual move exceeds the tolerance.
- Reduce activity-sync throttle to 30 seconds and consider the age of the last real position read.

## [0.3.0] - 2026-09-03

Initial public release.

### Added

- Dedicated support for Aqara Roller Shade Driver E1 (`lumi.curtain.acn002`).
- Open, Close, Stop and 0–100% position control.
- Battery percentage from Aqara manufacturer attribute `FCC0/040A`.
- Charging status.
- Calibration status.
- Motor-speed read/write: Low, Medium and High.
- Reverse-direction read/write.
- Pre-command position synchronization.
- Physical-button position synchronization using normal Zigbee/ZDO device activity.
- Optional periodic position polling.
- Derived `running` state.
- Lightweight Refresh and separate Refresh Advanced.
- Automatic debug logging shutoff.
- `singleThreaded` execution to prevent state/command races.

### Behavior notes

- `000D/0055` is treated as the authoritative E1 position source.
- `0102/0008` is intentionally not used as authoritative position because it
  proved inconsistent during real-device testing.
- Device Temperature was intentionally omitted after real-device testing did
  not establish a trustworthy interpretation.
- `SwitchLevel` was intentionally omitted. Hubitat's WindowShade Set Position
  is the canonical percentage control; arbitrary movement duration is not
  supported by the E1.
