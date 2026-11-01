# Aqara Roller Shade Driver E1 v0.3.2

Adds dimmer-app compatibility while retaining WindowShade controls.

- SwitchLevel exposes the shade to Dimmer Button Controller 3.
- setLevel delegates to existing percentage control; duration is accepted but ignored.
- Level tracks the normalized reported Position.
- Includes v0.3.1's +/-1% normalization and improved activity-sync timing.

Tested with a Philips Hue RWL021: 20% and 30% presets, closing, and matching Level/Position at 44% after physical movement and Refresh.

Continuous dimming is not supported. Automatic manual-movement synchronization was not verified in this test. See README for app setup and reporting limitations.
