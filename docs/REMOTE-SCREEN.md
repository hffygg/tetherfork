# Remote screen

See and control the Android phone (the one with the SIM) from the Android client: its screen live, touch, its keys,
unlocking, and typing with the client's own keyboard in any language.

It is an **extension** (`x.tether.screen`, [protocol §7](../protocol/PROTOCOL.md#7-extensions)). Nothing in Tether's
core changes: calls, texts, contacts and pairing work exactly as before, and a phone or client without it (an older
build, the iPhone app) never sees any of it.

## Using it

1. On the Android phone: **Settings › Remote screen** on. It is off until you turn it on. It needs the same debugging
   connection as call audio (Wireless or TCP debugging).
2. Put both phones on one local network: the same Wi-Fi, either phone's hotspot, or a VPN such as Tailscale. Bluetooth
   is too slow for a live screen, so it is not used.
3. On the client: **Link › Remote screen › Open**. The card says whether the phones share a network.

The viewer opens with bars above and below: Back, the phone's name, **Unlock**, **Full screen**; Back, Home, Recents,
volume and Power. Full screen shows the phone's screen as large as it fits, with the same buttons on floating bars; a tap
beside the picture hides or shows them.

- **Typing:** tap a text box on the phone's screen and the client's own keyboard opens (Gboard, Samsung Keyboard…,
  any language, swipe typing, emoji). What you type goes into that box. During a session the Android phone uses Tether's
  keyboard for this; the one it used before is put back when the session ends.
- **Unlock:** the lock screen is hidden from screen capture by Android, so it shows black: Unlock wakes the phone,
  swipes up and types the PIN or password (as key presses, like a hardware keyboard: a Samsung lock screen takes no
  other keyboard than its own). For a **pattern**, draw it once on the client's grid: the Android phone
  finds the pattern grid on its lock screen (its layout, which accessibility sees though the picture is black) and drags
  through the dots there. **Remember on this phone** keeps the PIN, password or pattern encrypted with a key in the
  client's Android Keystore; Unlock is then one tap (hold it, or ⋮ › Unlock PIN or pattern, to change or forget it).
- **Protected screens** (banking apps, password fields, some video apps) are black for the same reason. Touch still
  works on them.

The **⋮** menu:

- **Keep its display dark:** the Android phone's display panel is turned off while the picture goes on (as scrcpy
  does; remembered for next time). It lights again when the session ends. A phone that does not allow it says so.
- **Quality:** Fast (720 px wide, 2 Mbit/s, for a slow network), Balanced (1080 px, 6 Mbit/s, the default) or Sharp
  (the phone's full width, 12 Mbit/s). It changes at once, without reconnecting, and is remembered.
- **Screenshot:** the picture as shown, saved on the client to Pictures/Tether.

While a client is viewing, the Android phone shows a notification with **Stop**. During a session it runs its display
at 60 Hz (half the frames to record on a 120 Hz phone, so it stays cooler); its setting is put back at the end. Each
side pings the other every 5 s: a phone that hears nothing for 20 s (the other one left the network or slept) ends the
session, so nothing keeps running.

## How it works

| Step | Over | What |
| --- | --- | --- |
| 1 | Tether's link | The client asks: `x.tether.screen.start {w, bitrate}`, optionally with `{back, bport, btok}`: its own addresses, a port it listens on and a one-time token, for the dial-back (step 4). |
| 2 | The Android phone | If it is on, it starts a screen server: its own short-lived process (shell user, through the debugging connection; when that is off, as with a hotspot, which turns Wi-Fi off, the running call-audio helper starts it, with arguments of the server's fixed shape only). |
| 3 | Tether's link | It answers `x.tether.screen.offer {addrs, port, key, ivd, ivu}`: its local addresses and a one-time key. Refusals answer `{err}`: `off`, `no-adb`, `no-network`, `failed`. |
| 4 | Local network | The client connects to the first address that answers; at the same time the server connects out to the client's addresses on its own networks (dial-back: a hotspot may not let the client's connection in) and first sends the token. The first connection either way is kept. Then the client proves the key (HMAC of a fresh challenge). Every frame after that is AES-GCM sealed with a counter per direction, so a changed, replayed or dropped frame ends the session. |
| 5 | Local network | Down: the screen as H.264 (Android's `screenrecord`; read as it comes and sent from a queue, with a socket buffer of about a second so Wi-Fi pauses pass; the client reports about ten times a second how many frames arrived, so the phone knows how far the picture trails, including what waits in the network, and when that is more than 1 s the backlog is dropped and the picture starts afresh (0.4 s in the queue, with a small socket buffer, for a client that does not report), and the bit rate is lowered when that happens twice in 30 s or sending keeps waiting for the network; the client shows only the newest decoded picture), its size, "a text box got / lost focus", and what a command did. Up: touches, keys, typing, display dark or lit, quality, an unlock pattern, and how many video frames arrived. |
| 6 | Tether's link | `x.tether.screen.stop` when the viewer closes; the server also ends when its connection or the client's link ends. |

The Android phone's status carries `ext["x.tether.screen"] = {on, addrs:[{ip, prefix}]}` (only to a client that has the
extension), which the client's card uses.

Code: `android/core/.../core/screen/ScreenWire.kt` (the connection, shared), `android/app/.../ext/ScreenExtension.kt`,
`android/app/.../screen/` (sessions, server, keyboard), `android/client/.../ext/ScreenClientExtension.kt`,
`android/client/.../screen/` and `ui/RemoteScreenActivity.kt`.
