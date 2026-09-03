# Changelog

All notable public changes to this project will be documented here.

The project uses semantic versioning for public releases.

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
