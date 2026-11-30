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
  swipes up and types the PIN or password. **Remember on this phone** keeps it encrypted with a key in the client's
  Android Keystore; Unlock is then one tap (hold it to change or forget it).
- **Protected screens** (banking apps, password fields, some video apps) are black for the same reason. Touch still
  works on them.

While a client is viewing, the Android phone shows a notification with **Stop**.

## How it works

| Step | Over | What |
| --- | --- | --- |
| 1 | Tether's link | The client asks: `x.tether.screen.start {w, bitrate}`. |
| 2 | The Android phone | If it is on, it starts a screen server: its own short-lived process (shell user, through the debugging connection), not the call-audio helper. |
| 3 | Tether's link | It answers `x.tether.screen.offer {addrs, port, key, ivd, ivu}`: its local addresses and a one-time key. Refusals answer `{err}`: `off`, `no-adb`, `no-network`, `failed`. |
| 4 | Local network | The client connects to the first address that answers and proves the key (HMAC of a fresh challenge). Every frame after that is AES-GCM sealed with a counter per direction, so a changed, replayed or dropped frame ends the session. |
| 5 | Local network | Down: the screen as H.264 (Android's `screenrecord`), its size, and "a text box got / lost focus". Up: touches, keys and typing. |
| 6 | Tether's link | `x.tether.screen.stop` when the viewer closes; the server also ends when its connection or the client's link ends. |

The Android phone's status carries `ext["x.tether.screen"] = {on, addrs:[{ip, prefix}]}` (only to a client that has the
extension), which the client's card uses.

Code: `android/core/.../core/screen/ScreenWire.kt` (the connection, shared), `android/app/.../ext/ScreenExtension.kt`,
`android/app/.../screen/` (sessions, server, keyboard), `android/client/.../ext/ScreenClientExtension.kt`,
`android/client/.../screen/` and `ui/RemoteScreenActivity.kt`.

## Not yet

Keeping the Android phone's display dark while it is controlled, the picture's quality, a screenshot, and unlocking with
a pattern come in a later version.
