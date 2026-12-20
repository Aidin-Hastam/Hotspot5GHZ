# Hotspot5GHZ

[آموزش فارسی](README-fa.md) | English

Force the 5 GHz band on your Samsung mobile hotspot — no root required.

On some Samsung phones (tested on a Galaxy A56, SM-A566B, One UI 9), the
5 GHz hotspot option is greyed out or the hotspot silently falls back to
2.4 GHz, even though the hardware fully supports 5 GHz. Hotspot5GHZ uses
[Shizuku](https://shizuku.rikka.app/) to apply a pure 5 GHz SoftAP
configuration (non-DFS channels 36–48 are tried automatically) and restart
tethering, keeping your hotspot name and password unchanged.

**Current version: v1.1**

## What's new in v1.1

Compared to v1.0:

- **Three-state switch** — Off / 2.4 GHz / 5 GHz: turn the hotspot fully
  off and back on from the app, not just switch bands.
- **Live band status** — see the real active band and channel, plus a
  connection/Shizuku monitor (connected clients, Shizuku status, alert
  if Shizuku drops).
- **Manual channel selection** — Auto or fixed 36 / 40 / 44 / 48.
- **Connected devices** — list of clients connected to your hotspot.
- **Home-screen widget** and **Quick Settings tile** — control the
  hotspot without opening the app.
- **Status notification** with quick actions while on 5 GHz.
- **In-app Shizuku setup guide** — step-by-step card with tappable
  actions when Shizuku is not running or not granted.
- **Blue-and-black liquid glass UI** — fullscreen glass design, smooth
  animations on every button, animated band switch, and an opening
  animation.
- **About section** with source link and credits.

## Features

- **Three-state switch** — Off / 2.4 GHz / 5 GHz in one liquid-glass
  segmented control; flip to Off to turn the hotspot fully off, and back
  to 2.4 or 5 GHz to turn it on again.
- **Live status** — current band, channel, connected-device count, and a
  Shizuku status indicator (red / amber / green), refreshed automatically.
- **Channel select** — prefer Auto or a fixed channel
  (36 / 40 / 44 / 48).
- **Connected devices** — see who is connected to your hotspot.
- **Home-screen widget** — live band status with one-tap Force 5 GHz.
- **Quick Settings tile** — toggle 5 GHz from the control center.
- **Notification** — persistent status notification while the hotspot is
  on 5 GHz, with quick actions.
- **In-app Shizuku setup guide** — if Shizuku is not running or permission
  is not granted, a step-by-step guide card appears with tappable actions
  (install Shizuku-Next, open Wireless debugging settings, open Shizuku,
  grant permission) and smoothly disappears once everything is ready.
- **Liquid glass UI** — blue-and-black fullscreen liquid-glass design with
  smooth animations throughout.

## How to use

1. Install and start [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next)
   (recommended — it can start on boot and even without Wi-Fi; uninstall the
   official Shizuku first, as the signing key differs). The official
   [Shizuku](https://shizuku.rikka.app/) via Wireless debugging works too.
   New to Shizuku? Just open Hotspot5GHZ — the in-app setup guide walks
   you through every step with buttons that take you to the right place.
2. Open Hotspot5GHZ and grant the Shizuku permission.
3. Flip the switch to **⚡ 5 GHz**. The hotspot restarts on the 5 GHz band.
4. Flip to **2.4 GHz** to restore the default band, or **Off** to turn
   the hotspot fully off.

Your hotspot name and password are kept unchanged.

## How it works

- Runs with shell identity through Shizuku (no root).
- Sets `wifi_ap_chip_support5g=true`, stops tethering, applies a
  `SoftApConfiguration` with band 5 GHz and explicit allowed ACS channels,
  validates it, then starts tethering again.
- Tries channels 36 → 40 → 44 → 48, then auto-channel and bridged variants,
  stopping at the first one that comes up.

## Credits

Inspired by and built with the help of
[Delta](https://github.com/supershadoe/delta) — "Advanced hotspot settings
for Pixel-like devices" by supershadoe. Delta's approach of driving the
hidden `IWifiManager` / `ITetheringConnector` APIs through Shizuku is what
made this possible; this app adapts that idea for Samsung One UI 9, where
the bridged dual-band configuration no longer works.


## A note on how this was made

This app was **completely vibe coded** — written through conversational
AI-assisted development, iterated live against a real device, crash log by
crash log, until the 5 GHz hotspot came up. Expect pragmatic code, not
textbook architecture. Contributions and fixes are welcome.

## License

MIT — see [LICENSE](LICENSE).

<p align="center"><img src="icon.png" width="160" alt="Hotspot5GHZ icon"></p>

## Screenshots

<p align="center">
  <img src="screenshots/screenshot-1.jpg" width="300" alt="Hotspot5GHZ main screen, 5 GHz active">
  <img src="screenshots/screenshot-2.jpg" width="300" alt="Hotspot5GHZ channel selection and connected devices">
</p>

## Tested devices

| Device | Model | One UI | Android | Result |
| --- | --- | --- | --- | --- |
| Galaxy A56 | SM-A566B | One UI 9 | 17 | 5 GHz works (ch 36) |

## One UI compatibility

| One UI | Status |
| --- | --- |
| One UI 9 | Tested, works |
| One UI 8 / 7 / 6 | Untested — reports welcome |

## Known issues

- Shizuku must be running and permission granted; without root it stops on
  reboot (Shizuku-Next start-on-boot / no-Wi-Fi start helps on supported
  devices).
- Wi-Fi sharing must be OFF, otherwise band selection is locked.
- Some CSC/region overlays grey out the 5 GHz option in Settings; this app
  bypasses that, but a few firmwares may still reject the configuration —
  use the in-app log (Copy) when reporting.
- Connection/Shizuku monitor runs while the app is open.

## Changelog

See [CHANGELOG.md](CHANGELOG.md).
