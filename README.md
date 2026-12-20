# Hotspot5GHZ

[آموزش فارسی](README-fa.md) | English

Force the 5 GHz band on your Samsung mobile hotspot — no root required.

On some Samsung phones (tested on a Galaxy A56, SM-A566B, One UI 9), the
5 GHz hotspot option is greyed out or the hotspot silently falls back to
2.4 GHz, even though the hardware fully supports 5 GHz. Hotspot5GHZ uses
[Shizuku](https://shizuku.rikka.app/) to apply a pure 5 GHz SoftAP
configuration (non-DFS channels 36–48 are tried automatically) and restart
tethering, keeping your hotspot name and password unchanged.

## How to use

1. Install and start [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next)
   (recommended — it can start on boot and even without Wi-Fi; uninstall the
   official Shizuku first, as the signing key differs). The official
   [Shizuku](https://shizuku.rikka.app/) via Wireless debugging works too.
2. Open Hotspot5GHZ and grant the Shizuku permission.
3. Tap **Force 5 GHz**. The hotspot restarts on the 5 GHz band.
4. Use **Back to 2.4 GHz** to restore the default band.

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
