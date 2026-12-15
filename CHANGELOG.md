# Changelog

## Unreleased

## 1.5.2 — 2026-12-15

- **Calls no longer start late and echo after Android restarts itself on the SIM phone.** When the SIM phone's
  system restarted in the background (a soft restart or system crash), Tether's app came back by itself but the call
  helper kept running with a link to the old system: every call after that waited 5-12 s for its audio, lost the
  interception method and went out through `telephony_tx`, where the main phone heard its own voice coming back. Only a
  reinstall or a reboot fixed it (seen on a Galaxy S23 FE, One UI 8.5). The helper now checks its link to the system
  every 10 s and at the start of every call; once it is gone, the helper exits and the app starts a fresh one at
  once. The link log says "audio helper restarting: Android's system restarted under it".
- **The original project's call system (1.3.4 – 1.3.6) is taken as it is** (see "Original project 1.3.4 – 1.3.6"
  below): its microphone and earpiece handling, the **Muted** setting, call sounds from the start of an outgoing call,
  the SIM for a call (the one last used with that number) and one silent call no longer stopping call audio for good.
  This fork's own versions of those are dropped. Kept on top of it: the SIM phone's call screen with **Take the call
  here**, the screen turning on only for a ringing call, Home during a call, the quiet call notification and Samsung's
  call chip, the helper's start reasons and re-pairing, client calls in Android's Phone app, moving a call between
  phones, the decoder's concealment of gaps in the far end's voice, and asking for full-screen notifications only
  where Tether's own call screen is used. The remote screen, USSD as in 1.5.0 and scheduled texts are unchanged.
- **A call whose audio is on the main phone stays off the SIM phone's Bluetooth devices.** With a Bluetooth speaker,
  car or headset connected to the SIM phone, Android put every call on it, a bridged one too: the device played the
  other person and its own microphone went into the call next to your voice from the main phone (the far end heard
  you twice), and its voice link took a second or more to start. The SIM phone now moves such a call to its earpiece
  (muted as before) while the main phone has the call, and back to the Bluetooth device when the call comes back to
  the SIM phone. Only the call's audio route changes; Tether's link between the phones is not touched.
- **Android client: searching the chats in Messages is fast again.** Every letter typed folded the text of every
  message on the phone for search and sorted every chat into its category again, so the search slowed down with the
  number of texts. That work is now done once while the texts stay the same, and the list redraws when typing pauses
  (150 ms) instead of on every letter.
- **Android client: pin conversations and set the Android phone's ringer.** In Messages, select chats and tap
  **Pin**: pinned chats stay at the top of the chip they were pinned in only (All included), the most recently pinned
  first, with a 📌 before the name; **Unpin** puts them back. Pins are kept on this phone with the chips (no protocol
  change), and a deleted chat or folder loses its pins. The Link tab has a new card,
  **Android phone ringer**, with Ring, Vibrate and Silent; it waits for the phone's answer, shows its error in your
  language, and says when Vibrate and Silent need Do Not Disturb access for Tether; the Android phone now asks for that
  access (a setup step, and a notification when a client asks for Silent or Vibrate without it). Ideas from maharya19/tetherfork2
  (its issues 1 and 2), reworked: no false "did not answer" after the link comes back, the mode no longer jumps back to Ring,
  and another request's answer is ignored.
- **Android client: search inside a chat.** The magnifier in a conversation's header opens a search field: the newest
  text that holds what you type is shown and lit, the words are marked in every text that has them, "2 of 5" counts
  them, and the up and down arrows (or the keyboard's search key) go to older and newer ones. Back or ← closes it.
  Case, accents and Arabic / Persian letter forms do not matter, as in the other searches.
- **More in problem reports about how a call sounds.** The SIM phone's report now says which voice codec the mobile
  network used for the call (AMR-WB, EVS-WB, EVS-SWB…) and the network's own quality rating, read from Android's
  telephony registry (only those fields, never the line around them). The main phone's call log now says how Android
  handles the call's sound there: the audio mode, which microphone and speaker it uses, whether echo cancelling, noise
  suppression and gain control are on, every route change (earpiece, loudspeaker, Bluetooth) with its time into the
  call, and how long after the start the first audio, the other side's first sound and your first words came.
- **Android client: gaps in the far end's voice are filled without a buzz or click** (with the original project's
  1.3.8). The Opus decoder's concealment still fills a gap first (40 ms at full level, then faded out); where it gives
  nothing, the voice's last pitch period is repeated instead of the last 10 ms (a 100 Hz buzz), and the audio that
  comes back is cross-faded in from whichever of them was playing. The buffer now keeps its target queued when a frame
  arrives on time (about 20 ms more delay, far fewer gaps), and quiet audio trimmed or stretched is spliced without a
  click.

## 1.5.1 — 2026-12-03

- **Merged the original project's 1.3.3** (its Android parts; see "Original project 1.3.3" below). On the SIM phone: a
  dead Bluetooth L2CAP listener is reopened until it works, GATT pieces are capped at 512 bytes (a longer one crashed
  the app), and a phone with no way to put the client's voice into a call tells the client not to
  send its microphone (phones whose inject method opens, like the A54, are unchanged). On the main phone: Tether's
  calls appear in Android's call log (11+), and a **Read all** button in Messages. Carrier codes (USSD) stay exactly as
  in 1.5.0: the original's changes to them are not taken.
- **Any version from 1.5.0 on installs over any other, an older one too**, keeping the pairing and settings: every
  release from 1.5.0 on has the same Android versionCode, and the in-app update check compares version names. If a
  release goes wrong, install the last good one's APKs over it until a fix is out (docs/RELEASING.md, "Going back to an
  earlier version"). The branch `1.5.0` keeps 1.5.0's code as a reference. Updating from 1.5.0 to 1.5.1 needs one
  install by hand (1.5.0's own updater still compares versionCodes).

## 1.5.0 — 2026-12-03

- **Remote screen** (Android client and SIM phone): see and control the SIM phone from the main phone, in the Link
  tab. Its screen live, touch, Back / Home / Recents / volume / Power, full screen, **Unlock** (wakes it, swipes up and
  types the PIN or password; it can be remembered, encrypted), and typing with the main phone's own keyboard in any
  language. It works over a local network the two phones share (the same Wi-Fi, either one's hotspot, or a VPN), on its
  own encrypted connection; Tether's link only carries the request and a one-time key, as the extension
  `x.tether.screen`. Off until turned on in the SIM phone's Settings, which shows a notification with Stop while it is
  viewed. See [docs/REMOTE-SCREEN.md](docs/REMOTE-SCREEN.md).
- Remote screen, more (its **⋮** menu): **keep the SIM phone's display dark** while you control it, the picture's
  **quality** (Fast / Balanced / Sharp, changed live), a **screenshot** saved to Pictures/Tether, and **Unlock with a
  pattern**: drawn once on the main phone, then drawn on the SIM phone's lock screen for you. Each picture now shows as
  soon as the SIM phone's screen changes (it waited for the next change before).
- Remote screen runs cooler: the SIM phone records at 60 Hz during a session (put back after), and a session whose
  other phone vanished (left the Wi-Fi, fell asleep) ends within 20 s instead of keeping the SIM phone awake and
  recording. Both apps look up their network addresses at most every 10 s instead of on every status update.
- Remote screen over the SIM phone's **hotspot**: the main phone now connects through the hotspot itself. While the
  hotspot had no internet (the SIM phone's mobile data off), Android sent the connection over mobile data instead,
  and the SIM phone "could not be found". And with the hotspot on, the SIM phone's Wi-Fi (so wireless debugging) is
  off, so its screen server could not be started: the running call helper now starts it (that server only). Where the
  hotspot still does not let the main phone's connection in, the SIM phone's server now also connects out to the main
  phone (dial-back), and either one that answers first is used. When neither does, the journal says why. Both apps
  need updating for the dial-back.
- Remote screen said **"Connected, but no picture arrived"** in the middle of a working session, about 10 s after the
  picture changed size (the quality changed, or the SIM phone turned): only the session's very first picture was
  counted, so the next size's picture never ended the wait. And the main phone's own connection to the SIM phone
  always failed (the Android client lacked the "view network connections" permission, granted without a prompt),
  leaving only the SIM phone's dial-back to connect; both ways are tried again.
- Remote screen **lag** on a slow link (another phone's hotspot): the Android phone keeps only about 0.2 s of video
  waiting to be sent (it used to queue seconds of it), and lowers the bit rate by itself (down to 1 Mbit/s) when the
  network cannot carry it. The Android client keeps its Wi-Fi out of power saving while the remote screen is open.
- Remote screen **dropped** each time the picture's bit rate was lowered, and when its quality was changed: the
  Android phone's server took the end of the old recording for the end of the session. A connection that drops anyway
  is now taken up again by itself (three times a minute at most) instead of asking to reconnect. The Android client's
  decoder runs at full speed (it was told nothing of the frame rate and could fall behind), a video unit is waited for
  instead of dropped when the decoder is busy, and the journal shows the decoder's figures at the end of a session.
- Remote screen **fell further and further behind** after a while, worst with fast changes: the video queued up in
  screenrecord's pipe and the socket and never caught up. The Android phone now reads screenrecord as it comes, knows
  how old each part is, and when the picture trails by more than 0.4 s drops the backlog and starts afresh with a whole
  picture (the bit rate is lowered when that happens twice in 30 s). The socket keeps only about 0.1 s, and the client
  shows only the newest decoded picture. The decoder's figures now reach the journal also when the screen is closed.
  The main phone also takes Wi-Fi's high-performance lock next to the low-latency one: Android honours low latency
  only while the screen is in front (split screen, a notification shade), and Wi-Fi power saving then delivered the
  video in bursts.
- Remote screen **stuttered on a hotspot**: the catch-up above fired every few seconds, even at 1 Mbit/s, and each
  one stopped the picture for a moment. Its send buffer was too small for Wi-Fi, which delivers in bursts with pauses of
  a few hundred ms. The buffer now holds about a second, and the main phone reports about ten times a second how many
  frames arrived, so the Android phone still knows how far the picture trails (also what waits in the network) and
  starts afresh only past 1 s. An older main phone that does not report gets the small buffer and the old rule.
- Remote screen **Unlock with a password** did nothing: the screen woke and the swipe showed the password box, but
  the password went to Tether's keyboard, which a Samsung lock screen does not use, and the phone went dark again. The
  Android phone now types it as key presses (as a hardware keyboard would) and presses Enter. PINs already worked this
  way. Both apps need updating.
- Android client: a chat with new texts **opens at the first unread one** again. It did go there, but the redraw that
  followed (the chat being marked read) put the list back at its end.
- Android client: **Copy number** for a text's sender: in a chat's ⋮ menu (or hold its name at the top), and in the
  Messages tab with one chat picked (hold it).
- Android client: the Link tab's **Network** page has a **Refresh** button, and asks again by itself (every 10 s) after
  an answer like "helper did not answer", instead of keeping that answer until a switch is flipped.
- Android client: **text notifications show a message-bubble icon** in the status bar and the notification shade
  instead of the Tether phone icon. Call and missed-call notifications keep the phone icon.

- SIM phone app: on Samsung phones with Samsung's own chips (Exynos), **Muted** now uses Android's microphone mute
  instead of Samsung's switch, which **Kept out of the call** uses. On a Galaxy S23 FE (One UI 8.5) Samsung's switch
  was accepted but left the microphone in the call: the other side heard a faint late copy of the caller's voice ("like
  in a hall"), gone with the phone in another room. The call still checks that the main phone's voice gets through and
  turns the mute off if it does not.
- SIM phone app: **the call screen no longer wakes the phone by itself.** Only a ringing call pops up (and turns the
  screen on, once); a call placed from the main phone, or one already answered, stays in the notification. The power
  button and Home now leave the call screen like any other app, and a call whose audio is on the main phone is no
  longer shown over the lock screen. Calls keep their own call notification (and Samsung's green call chip in the status bar).
- SIM phone app: **the call screen has this fork's round icon buttons again**, with what the original project's call
  screen added: call waiting (Hold & answer / End & answer), swap, the SIM choice, the digits typed on the keypad and
  the screen going dark at the ear. A call on the main phone shows Take the call here, Speaker and End.

## 1.4.3 — 2026-11-29

- Android client: **Contacts tab redesign.** Contacts are grouped under alphabet headings (A–Z, Persian letters in
  Persian alphabet order, and `#`), each section and Favourites inside its own rounded card with quick Call and Message
  buttons, a vertical fast-scroll alphabet rail with a floating letter bubble, and long-press bulk selection (Star /
  Unstar, Copy, Block / Unblock, plus Call / Message / Edit for a single contact). A renamed contact moves to its new
  place at once.
- Android phone, on top of the original project's call screen: **Take the call here** for a call bridged to a
  client (its audio comes back to the phone; the client can move it back), a **silent incoming pop-up** (Telecom
  already plays the ringtone; the channel's own sound played just before it), and once the call screen has been shown
  the call notification stays in the bar without popping up over the screen again.
- Merged the original project's 1.3.1 and later (46 commits): their takes on this fork's work (USSD through the
  dialer only after a carrier refuses the background API twice in a row; scheduled texts more than an hour late marked
  "missed" instead of sent late), their own call screen on the Android phone (mute, keypad, hold / swap, audio route,
  call waiting, SIM choice, proximity), a clearer main screen (setup steps, Home, Pairing, Settings, Help), the call
  volume kept across restarts, Turkish, the client's microphone wait (#54) and many tests. The iPhone parts are left
  out.
- Merged the original project's 1.3.2 release: its last changes are to the iPhone app's tests and CI only, so
  nothing in the Android apps changes from it.

## 1.4.0 — 2026-11-28

- **Scheduled texts** (both apps). In a chat, type a text and hold Send: later today, tonight, tomorrow morning or any
  date and time. The SIM phone keeps it and sends it then, even if the main phone is off or away; it waits in the chat
  as a dashed bubble (tap: send now, change the time or text, delete). Every scheduled text is in one list, from the
  clock beside ⭐ in Messages; chats with one waiting show a clock. A text the network refuses stays there, marked
  "Not sent". On Android 12+ the SIM phone asks for exact alarms through its adb, so texts go out on the minute
  (without them Android may send them a few minutes late). New protocol messages `sms.schedule`, `sms.unschedule`
  and `sms.scheduled`.
- Android client: **chat categories and folders.** Chips above the Messages list: Personal, Codes, Banking and Other,
  sorted automatically by the sender and what it writes (English and Persian), and folders of your own (＋, like
  Telegram's: pick chats, or take every chat from contacts, not from contacts, or unread). Arrange the chips by dragging
  them (long-press a chip, then Arrange chips); the built-in categories can be hidden, your own folders edited or deleted. Move picked
  chats into several categories and folders in one step, or out of every category (they stay in All).
- Android client: missed calls and texts each have their own notification group, so they are no longer bundled
  together.
- Android client: Network, Pairing and Diagnostics open as their own pages from the Link tab; Back returns to it.
- SIM phone app: the audio helper's row says why it did not start, Start answers, and a button offers to pair Wireless
  debugging again when that is the likely cause.
- SIM phone app: a carrier that answers a choice with the same menu again is shown that menu (it was taken for "no
  answer"); a menu left without an answer is closed. The main phone's Reply / Cancel for an open menu is back.

- Android client: the "full-screen notifications are off" warning shows only when incoming calls would ring in
  Tether's own call screen. Calls in the Phone app ring in its own screen and never need that permission, which Android
  may switch off again with every update installed outside the Play Store.

- Android client: **see whether a text you sent arrived.** Under a text sent from this phone: "✓ Sent" when the
  network took it, then "✓✓ Delivered" (in teal) when the recipient's phone confirmed it. The SIM phone already
  forwarded both reports; the client kept only "sent", and lost track of the text once its real copy came from the SIM
  phone, which happens before the delivery report. Networks that send no delivery reports leave it at "Sent".

## 1.3.2 — 2026-11-27

- Android client: **smoother call sound when the link hiccups.** A frame from the SIM phone that is not there in time
  (Bluetooth sometimes delivers one late) is now filled by the Opus decoder's own concealment, which continues the
  voice, at full level for 40 ms and then faded, instead of repeating the last 10 ms while fading out (a short, audible
  dropout). The problem report says how much of each call the decoder filled.

## 1.3.1 — 2026-11-27

- Android client: **call sounds from the start of an outgoing call.** Until the other side answered, nothing played:
  not the network's ringback or announcements ("the number you dialed is switched off…") coming from the SIM phone,
  nor the client's own ringback. The call was reset from "dialing" to "new" as it was created, and the call audio
  runs only while a call is dialing, active or on hold. It now starts as the call starts dialing.

## 1.3.0 — 2026-11-27

This fork ships the Android apps only (the SIM phone app and Tether Client; no iPhone app). It includes everything
in the original project's 1.2.5, below, plus these changes:

- Android client: **select texts in a conversation**. A long press selects a text (tap more to add them); the header
  then shows how many, with Star / Unstar, Copy (the selected texts together, oldest first) and Delete (asks first).
  With one selected: Select text, to copy part of it (also by holding the selected text again, as Telegram does),
  and Send again for a text that was not delivered. Starred texts show a star by their time; stars are kept on this
  phone. Back or ✕ stops selecting. This replaces the Copy / Delete menu.
- Android client: **Starred messages**. A gold star beside the search field on the Messages tab opens the chats that
  have starred texts (how many, and the newest one); tap a chat for its starred texts, newest first; tap a text to open
  it in its conversation (scrolled to it and lit for a moment), hold it to unstar or copy. Both lists can be searched.

- Android client: **low-battery alert for the SIM phone**. Link › Low battery alert (off, or 10 % to 50 %; 20 % by
  default): when the SIM phone is not charging and its battery falls to that level, a notification says so, and it
  alerts again at every 5 % below it (nothing changes in between). It goes away when the phone charges or rises above
  the level. It has its own notification category, "Android phone battery", and its own group in the notification
  shade, apart from texts. Texts are now conversation notifications (a shortcut per conversation), so Android 11+
  lists them in the shade's Conversations section, apart from the app's other notifications such as this alert.

- Android client: **the Messages list looks like a phone's messaging app**: a thin line between conversations; the
  date on the right (the time today, "Yesterday", the weekday this week, else the date) and under it a round count
  of unread texts instead of "(3)" after the name; unread conversations in bold with a brighter preview and a teal
  date; two lines of the last text, in its own direction; a person icon for numbers that are not contacts.
- Android client: **act on several conversations at once**. A long press starts selecting (tap more, or select all);
  the search row becomes a bar with how many are selected and a row of actions: Read, Mute / Unmute, Block / Unblock,
  Delete (asks first), and Call when one is selected. They stay above the list while it scrolls. Back or ✕ stops
  selecting. This replaces the long-press menu, whose actions are all there.

- Android client: **conversations laid out like a phone's messaging app**:
  - a heading for each day (Today, Yesterday, then the weekday and date) in a chip between two lines, instead of a
    date under every text; while you scroll, the day stays pinned at the top once its heading has gone off screen;
  - each line of a text runs in the direction of its first letter: Persian right to left, English left to right;
  - the time beside each bubble, once for texts sent in a row in the same minute, with "Sending" or "Not delivered"
    under it; the SIM only in conversations that used more than one SIM;
  - an "Unread messages" line above the texts that were unread when you opened the conversation, which opens there;
  - bubbles in a run from one side sit closer together.

- Android client: **Recents grouped by day**, like a phone's own call log:
  - a heading for each day (Today, Yesterday, then the date) over a card of that day's calls;
  - on each line: the direction as an arrow (missed and declined in red, blocked crossed out), the name (red when
    missed), the SIM, how long the call took, and the time;
  - calls in a row from the same number with the same direction share one line with a count, for example "(2)";
  - while you scroll, a bubble at the top names the day you are in, and fades a moment after you stop;
  - tap still calls back.
- Android client: **delete several calls at once** in Recents. A long press starts selecting; tap more calls, or a
  day's heading for the whole day (tap it again to unpick the day). A bar at the bottom shows how many are selected,
  with Select all (an icon, lit when everything is picked; tap again to unpick all) and Delete (asks first); ⋮ there
  opens the old one-call menu (call, message, copy, block) when one line is selected. Back or ✕ stops selecting.

- SIM phone, USSD: a carrier menu can be answered while the SIM phone is locked. Its screen went off while the menu
  waited for your reply, so the reply found "no menu". Now:
  - every read of the menu wakes the screen first;
  - a reply waits up to about 3 s for the menu to show again;
  - the answer reaches the main phone sooner: the SIM phone checks for it every 0.3 s instead of every second.

- Android client: the keypad's digits line up. Each digit is centred over its letters and in its key, and keys
  without letters (1, *, #) keep an empty letters line, so every digit sits at the same height, as on a phone's own
  dialer. The same fix centres the number typed above the keypad, the name under it, and the call screen's texts.

- SIM phone: **USSD codes as the phone's own dialer runs them.** Some carriers refuse codes sent through Android's
  background USSD API ("The carrier refused the code") but answer a dialed code. Where Tether's Wireless debugging is
  paired, the SIM phone now:
  - dials the code on the chosen SIM;
  - reads the answer from the phone's own USSD dialog;
  - closes final answers, so no dialog is left on the SIM phone's screen;
  - keeps a carrier menu open for a reply from the client: new `ussd.reply` / `ussd.cancel` messages and an optional
    `session` field on `ussd.result`.

  Without Wireless debugging it uses the background API as before. A code is never sent both ways.
- Android client: a carrier menu open on the SIM phone is answered directly (Reply, Cancel); a menu in a final answer
  still goes out as a new code. A code dialed in the Phone app with Tether's calling account (or a `tel:` link) now
  opens the USSD screen instead of starting a call that never connected.

- Android client: **USSD codes** (carrier codes such as *123#). A new button under the call buttons on the keypad
  opens a screen where you:
  - choose the SIM, type a code and see the carrier's answer;
  - answer a menu by typing your choice: it is sent as a new code that carries it (*123# then 2 sends *123*2#), which
    most carriers accept;
  - send a recent code again with one tap.

  A code typed on the keypad and sent with a call button runs as USSD on that SIM, as on a phone's own dialer. It
  uses the SIM phone's existing carrier-code support (`ussd.send`): no protocol change, and the SIM phone's app needs
  no update. Like Android's USSD API, it gets one answer per code.

- SIM phone: no notification sound before the ringtone. The incoming-call notification's channel played the default
  notification sound just before Android's ringtone. It is now a silent channel; the ringtone and its vibration are
  Android's, unchanged.

- Android client: a call on another device (the SIM phone took it, or it was answered there) now stays in the
  notification bar, "Call on another device" with a **Move here** button. A tap on it opens Tether. Before, the way
  back was only the banner inside the app. It is quiet (no sound, no pop-up) and goes away when the call ends or comes
  back here.

- Android client: **Move here** puts the call straight into the Phone app's call screen again. Before, a call taken
  back from the SIM phone rang in the Phone app like a new call, and answering it then barely worked. Since the
  Phone-app calling accounts came in, a call that already runs (moved here, answered on the SIM phone, live after a
  reconnect) was reported to Android as a new incoming call. It is now handed over as an outgoing call, which Android
  shows in the call screen without ringing, and "Move to the Phone app" does the same for a running call. Both need
  the Phone permission; without it the call shows in Tether's own call screen, as before. The Phone app's call history
  may list such a call as outgoing.

- SIM phone: **one silent call no longer stops call audio for good.** The "This Android phone's software gives
  Tether no call audio" notice could appear after a single call whose first 6 seconds were digital silence (a far
  end that says nothing on VoLTE). From then on every answered call went back to the SIM phone, so the client's call
  screen closed as soon as you answered.
  - The check now waits 15 seconds of silence.
  - Only that call goes back to the SIM phone.
  - The phone is remembered as giving no call audio only after two such calls in a row.
  - Every Tether install tries again; test builds share a version number, so a new install did not clear it before.

- SIM phone: once Tether's call screen is up, the incoming-call notification no longer pops up over it and keeps the
  screen awake. It stays in the notification bar with Answer and Decline, on a quiet channel ("Call in progress
  (quiet)"). The ringtone is unchanged: Android plays it. The next call starts with the usual pop-up again.

- SIM phone: **Take the call here.** The call screen on the phone with the SIMs has a new button while the call's
  audio is on the phone in your hand. It moves the call to the SIM phone's own earpiece and microphone, as for a call
  answered there. The client shows the call "on <SIM phone>" and can take it back with **Move here**. No protocol
  change: the client is told through the call updates it already gets.
- SIM phone: **a full call screen.** It now has the same round buttons as the client: Mute, the audio route
  (earpiece, speaker, Bluetooth, headset), Keypad (DTMF), Hold and End, and Decline and Answer while ringing.
  Mute and the route show only while the call is on the SIM phone itself. The phone maker's own call screen can't
  show these calls while Tether is the SIM phone's phone app, which Tether needs to control calls.

- Android client, calls in the Phone app:
  - **An incoming call could ring in Tether's own screen instead of the Phone app.** The calling accounts were
    removed and added again whenever the SIM phone's status briefly listed fewer SIMs (while reconnecting, after a
    restart or after pairing again). Android then forgot they were turned on. An account now stays registered while
    the setting is on.
  - **Which accounts are on** is read from the accounts Android can call with (as the Phone app does) once the Phone
    permission is allowed. An account Android refuses is skipped.
  - **The link log** says where each incoming call went, and why if not to the Phone app.
  - **Tether's call screen** has **Move to the Phone app** (the call goes on, nothing is sent to the SIM phone) for a
    call shown there, and **Phone app call screen** for a call already in the Phone app. Tapping the call banner opens
    the Phone app's call screen for such a call.
  - **Link › Calls** says when an incoming call in Tether's own screen can't wake the screen: since Android 14 that
    needs full-screen notifications allowed for the app. A button opens that setting.

- Test builds (CI artifacts, and builds without the release key on any computer) are all signed with one shared test
  key, `android/test-signing.keystore`, so each installs over the previous one. Before, every CI run and every computer
  signed with its own random debug key and Android refused the update. Coming from such a build, uninstall once.

- Android client: **calls in the Phone app**. A new switch, Link › Calls › "Use the Phone app for calls" (on by
  default), makes the Android phone's SIMs calling accounts of this phone, one per SIM ("Tether · Work"). Calls then
  ring in the Phone app with its call screen and ringtone, can be dialed from its keypad, contacts and call history,
  and are logged there. Android asks you to turn the accounts on once (Open calling accounts). Until you do, or with
  the switch off, calls use Tether Client's own call screen as before. The protocol and the SIM phone's app do not
  change. Calling from Tether Client's own keypad through the Phone app needs the Phone permission. A missed call
  that rang in the Phone app is not notified a second time.

- This fork is Android only: the iPhone app, the Swift SDK and their tooling are removed. The Android apps, the Kotlin
  library and the protocol are unchanged.
- Android client: new buttons throughout. Every button now shows a ripple when pressed, looks disabled when it is
  disabled, is at least 48dp tall and wraps its text, so large font sizes and Persian no longer clip. TalkBack
  announces each one as a button, with a description for icon-only ones.
  - Tabs have icons, a highlight behind the selected one, and a red count badge for missed calls and unread texts.
  - Keypad: round keys with a ripple and a key-press haptic. Backspace sits next to the number (hold it to clear).
    A green call button per SIM, disabled while the number is empty. The keypad is no longer rebuilt on every key.
  - Call screen: round actions with a label under each (Mute, Speaker / Bluetooth / Headset, Keypad, Hold). They
    fill with the accent colour when on. Answer, Decline and End call are large round buttons.
  - Conversation: call and menu icons in the header, a round Send button (disabled while the text is empty), and a
    SIM chip.
  - Recents, Contacts and Messages: Clear all, New contact and New message are icon buttons beside the search field.
    The call banner and the error banner show a ripple when tapped.
  - Link: the data SIM is a row of choices with the chosen one filled; the quieter actions use quieter styles.

## Merged from the original project (amirwmr/tether 1.2.6 – 1.3.8)

The sections below are the original project's releases since 1.2.5, merged into this fork (its iPhone parts do not
apply here). From 1.3.6 its call system is taken as it is (see Unreleased above for what this fork keeps on top of it);
elsewhere, where both changed the same thing, this fork keeps its own version (USSD, the remote screen, scheduled
texts).

## Original project 1.3.8 — 2026-12-09

### iPhone

- Keypad: holding the delete key clears the whole number, as in Tether Client (#101).

### Call audio

- iPhone and Android client: calls sound smoother and cleaner. The playout buffer now keeps its target queued when a
  frame arrives on time; it kept that much only just after a frame went in, 20 ms (a frame) less, so frames that came
  as late as the link allows were filled in anyway. Calls played 20–30 ms under their own target and filled in
  0.5–3.8 % of every call without losing a frame (the owner's calls, 2026-12-08). On a simulated link like that one,
  the filled-in audio drops from 340 to 225 ms per minute for about 15 ms more delay; on the reference link from 184 to
  35 ms. A gap is now filled with the voice's own last pitch period, held 10 ms and faded out, and the audio that comes
  back is cross-faded in; it used to loop the last 10 ms, a 100 Hz buzz in every gap. Quiet audio trimmed or
  stretched to keep the delay steady is spliced without a click.
- Android phone, Automatic uplink method: when the phone takes your voice's track clearly slower than real time (it is
  then not going into the call), the helper switches to the next method during the call, and later calls start with
  the one that carried your voice. A Xiaomi on Android 16 took `intercept` at about 14.8 kHz and the far end heard
  nothing until `telephony_tx` was chosen by hand (#104).

## Original project 1.3.7 — 2026-12-07

### Call audio

- Android phone, Samsung phones with a Qualcomm chip (Galaxy A73, A52s and others): the default microphone setting
  (Auto) now keeps the phone's own microphone out of bridged calls too. While your voice goes in through the in-call
  music path (`telephony_tx`) it uses Android's microphone mute, which on these phones leaves your voice in the call; it
  checks that during the first call and turns the mute off for good if your voice does not get through. Until now only
  **Muted** did this, and Auto left the microphone on, so the far end heard the room around the phone (seen on a
  Galaxy A73 with One UI 8).
- Android phone, Samsung phones with a Qualcomm chip: the phone's own earpiece is now silent during a bridged call
  (One UI 8 ignored the voice-call mute, so it only went down to its lowest call volume and could still be heard, #13).
  Tether mutes the earpiece at the audio system's call output (`device_mute`), which leaves the far end's voice to the
  iPhone and your voice to the far end untouched, and switches it back on when the call ends or the helper restarts.
  Verified on a Galaxy A73 in a real call.
- The audio helper no longer stops restoring the phone's own call audio at a call's end when the call's capture or
  playback is already torn down (reading them threw; seen on a Xiaomi Mi 8): it crashed, or left the call's local
  changes in place until it started again (#98, thanks @arefbhrn).
- On a rooted Qualcomm phone without a vendor microphone key (Magisk, Shell allowed, and only after you tapped a root
  action in Settings › Call audio fix (root), so Tether never asks for root by itself) the Android phone's own
  microphones are kept out of bridged calls in the audio codec: the helper holds the codec's microphone inputs at
  `ZERO` for the call, before the DSP mixes the iPhone's voice in, with the default setting and with **Muted**.
  Android's mic mute silenced the iPhone's voice too on these phones, and the redirect mode broke the uplink on the
  Mi 8; with the codec mute its far end hears only the iPhone. The iPhone and the Android client need no change (the
  Android phone's microphone is the SIM phone's own).
- On the same rooted Qualcomm phones the earpiece is switched off in the codec for bridged calls (its Rx input mux held
  at `ZERO`) instead of only held at the lowest call volume; the far end's voice reaching the iPhone is captured before
  the codec and is unchanged (verified on the Mi 8: the earpiece silent, the iPhone hears the far end) (#99, thanks @arefbhrn).

## Original project 1.3.6 — 2026-12-07

### iPhone

- Messages: swipe down over the conversations with two fingers to select several at once, as in Apple's Messages; a
  tap still opens a conversation (#93). Tether Client already selects conversations with a long press and then taps.

### Call audio

- On phones whose call capture also records what Tether puts into the call (Galaxy A05s, Snapdragon 680), the client
  heard its own voice coming back. The Android phone now notices when the far end's audio follows the client's voice
  at a fixed delay and turns those moments down by 20 dB; the far end talking over it still comes through. Phones
  without that echo are not changed. The call figures say when it happened (#76).
- Qualcomm phones whose audio configuration wires no route into the call's uplink (no `afe-proxy-playback` path, and
  in-call music not routed to Telephony Tx; seen on a Xiaomi Mi 8 with a custom Android 13) are recognised: Tether no
  longer reports the iPhone's voice as going in via `telephony_tx` while it went nowhere. No injection is opened, the
  link log and the self-test say why, the phone's own microphone stays on (you are heard through it), and the iPhone
  and Tether Client stop sending their microphone over the link. Nothing changes on phones that have such a route, nor
  on any Samsung (their audio system is Samsung's own; a Galaxy A05s without that path is heard through `telephony_tx`).
  (#94, thanks @arefbhrn)
- On such a phone (nothing reaches the call; never a Samsung) rooted with Magisk, the Android app's Settings › Call
  audio fix (root) builds a module from the phone's own files that adds the missing `afe-proxy-playback` path through
  the in-call music mixer (and the second SIM's in-call music where the phone lacks it, as a OnePlus Nord N100 did) and
  installs it through Magisk (**Install fix**, then a restart), says when it is on, and removes it again
  (**Remove fix**). It overlays two vendor audio files, each the phone's own with one change; nothing on the vendor
  partition is written, and removing the module and restarting restores them. `su` is asked only once you tap a button
  in the card; Magisk then asks you to allow root for Shell. With it the Mi 8 has two-way call audio. Other root tools
  are not offered it (#96, thanks @arefbhrn).

### SIM for texts

- **SIM for texts** (Link › Messages on the iPhone and in Tether Client, with two SIMs): the SIM a *new* message
  starts on. *Phone's default* (as before, and still the default) or one of the SIMs by name; a SIM no longer in the
  Android phone falls back to the phone's default. It is also where a new message to a number you have no
  conversation with starts (#97, thanks @ppouria).
- **A reply goes out on the SIM the text came in on.** A conversation starts on the SIM its other side last wrote
  to (a text from the other side moves it, also over a SIM you had chosen; your own texts do not), and still
  remembers the SIM you pick with the SIM button. It wins over *SIM for texts*, which only decides where a
  conversation has none. Conversations that existed before this version take it from their newest incoming text,
  and a SIM you picked in one stays until the other side writes on another SIM.
- Calls do not follow texts: with *SIM for calls* on *Phone's default* a call still takes the SIM you picked in the
  conversation with that number, else the Android phone's default, as in 1.3.5.
- A conversation that is open follows a text that arrives on the other SIM, and *New message* starts on the SIM of the
  number's conversation once its number is typed (until the SIM button is used there). In Tether Client a new message
  opens the number's conversation, which starts on its SIM in the same way.

### Android phone

- On L2CAP the Android phone drops a record that arrives twice, damaged or after a lost one, and keeps the session
  (protocol §4), instead of ending it: a OnePlus Nord N100 (Android 11) received such records from an iPhone 17 about
  11 times a minute during calls, and each ended the session and restarted the iPhone's call audio. The counter only
  goes up and nothing unauthenticated is used; more than 30 bad records within 10 s still end the session, and the link
  log says how many were dropped or lost. Because such a record may have held a hang-up or an answer, the phone then
  sends the state of every live call to that client again (at once and 3 s later), and the iPhone and Tether Client
  hang up or answer again for a call that still rings or stays up 2 s after they asked. The wire format is unchanged,
  and older apps keep working. May also help #50 (`framing: zero-length record`). The iPhone and Tether Client still
  receive strictly: no report shows such damage in what they receive, and iOS does not show where an L2CAP packet
  starts (#95, thanks @arefbhrn).
- `tools/dbg.sh l2cap off|on` turns the Android phone's L2CAP listener off (clients link over GATT) to compare the two;
  it turns itself back on after 30 minutes. A stopped peripheral no longer offers the PSM of its closed channel (#95,
  thanks @arefbhrn).

## Original project 1.3.5 — 2026-12-06

### Fixes

- Tether Client 1.3.4 no longer crashes when a conversation opens or a text arrives. Its one-time-code detection used
  a pattern that Android's regex engine rejects (the host JVM of the unit tests accepts it); it now spells out the
  Unicode digit and space classes and finds the same codes (all 63 shared examples). A unit test now fails on such
  JVM-only patterns. The iPhone has its own extractor and was not affected. Fixes #79, #89 (#82, thanks @ashkanRmk).

### Android phone

- **Settings › Uplink method** chooses which way into the call (`intercept`, `telephony_tx`, `policy_mix`) a bridged
  call tries first; the others are still tried after it. **Automatic**, the default, works as before (the last
  self-test's choice first), and a self-test no longer replaces a manual choice (#80, #37, thanks @NotMRGH).

### iPhone

- A conversation shows the text you just sent all the way to the end, with its "Sending…" / "Sent" line, also when
  the Android phone's copy replaces it, and keeps the end in view when the keyboard comes up. Tether Client keeps the
  end in view after you send, and no longer jumps to the end while you read older texts and a status changes.
- Another Android phone running Tether nearby no longer keeps the iPhone from its own phone: a phone that refuses this
  iPhone is left alone for 10 minutes while the iPhone keeps waiting for the paired one, and pairing tries the next
  phone before it says "Pairing code expired" (#88). Tether Client does the same.
- The iPhone keeps a working link when the Android phone reports that its Bluetooth services changed: any app there
  that adds or removes a Bluetooth service sends that, and the iPhone restarted the session each time (four times in
  two days in the owner's log; in a call that cuts the audio). The session is now asked to answer and kept if it does;
  over GATT, or when Tether restarted on the Android phone, a new session starts as before. Tether Client never
  restarted for it.
- While the iPhone looks for the Android phone (after scanning a pairing code, or when the phone is out of reach), the
  status strip says "Searching…" in orange instead of a red "Out of reach", and Link says "Searching for Android
  phone…" with what to check: Tether open on the Android phone, Bluetooth on in both (#77, #86, thanks @ashkanRmk).
  Tether Client already says "Looking for the Android phone…" there.

### Android client

- A failed L2CAP write now ends the session at once and a new one starts; it used to close the channel silently, and
  the link stayed dead until the 80 s silence check. After two established L2CAP sessions lost their stream (or a
  framing error) within 15 minutes while Bluetooth stayed connected, Tether Client runs the next session on that
  connection over GATT; the setup after that session prefers L2CAP again (#50, #87, thanks @ashkanRmk). Not on the
  iPhone: its L2CAP streams already report a failed write themselves, and the repeated drops of #50 were seen only
  between two Android phones.

### Calls

- A call you hang up on the iPhone or in Tether Client no longer comes back as "active elsewhere" a few seconds later.
  When the network is slow to confirm a hang-up (5.2 s on a VoLTE call in the owner's test), Android shows the call
  as active again for a moment before it ends; the clients now ignore that and ask the Android phone to hang up again.
- The ringback of a call you dial now starts when the other phone really rings, as on a real phone: silence after the
  tap until the network says the far end rings, then the tone. The Android phone reads that from the network (its
  helper's precise call state) and tells the iPhone and Tether Client (`alerting`); with an older Android phone app, or
  where that state is not available, the tone starts 3 s after the dial. Once the other side was heard or answered,
  the tone never comes back for that call (it could start again over the far end's audio, #64).
- **SIM for calls** on the iPhone (Link › Calls) and in Tether Client (Link › Calls), shown with two SIMs: *Phone's
  default* (as before, and still the default), one of the SIMs by name, or *Ask every time*. Calls from Contacts,
  Favourites, Messages, links, Shortcuts and Siri follow it; the Keypad's SIM choice and Recents calling back on the
  SIM the call used still win, and the setting's SIM wins over the SIM chosen for texts in a conversation. *Ask every
  time* lists the SIMs by name before the call; a SIM no longer in the phone falls back to the phone's default (#81).

### Call audio

- On Samsung phones with call forwarding enabled in Tether, the self-test and Android phone's link log report when
  neither forwarding switch answers (#83, #64, thanks @ashkanRmk). The clients display the result reported by the
  Android phone.
- Give a newly started Telephony Tx track a brief chance to reach the call if Android initially reports another
  device, still inside the same 500 ms route check (#84, #37, thanks @ashkanRmk). The SIM phone checks the route for
  both clients.

## Original project 1.3.4 — 2026-12-05

### Android phone

- "Show the call screen on this phone" switched off now also keeps the Android phone's screen off while a call rings
  and a client (iPhone, Tether Client) is linked: only its notification, with Answer and Decline, shows (#59, #75).
  A call you answer or dial on the Android phone still shows its screen.
- Sync on the SIM phone preserves the clients' existing texts, recents and contacts when Android temporarily
  fails to read them. The next successful sync applies deletions normally (#67, thanks @ashkanRmk).
- On the GATT fallback link, the SIM phone sends smaller sync pages and briefly defers bulk sync at call setup.
  Ringing and call audio can go ahead as soon as the current record finishes (#69, thanks @ashkanRmk).

### iPhone

- A conversation no longer jitters while you type: the text field keeps its own state, so a keystroke no longer
  redraws and measures the whole transcript (#78).

### Call audio

- **Samsung call forwarding** (Android phone › Settings, Samsung phones only, **off by default**; #34, thanks
  @najjarimehran98): on Samsung phones where none of Android's ways into a call opens (Galaxy A14 / A22 class, #64),
  the audio helper can use Samsung's own call-forwarding mode as a last resort: the phone's microphone and earpiece
  leave the bridged call, the client's voice goes in, and the other side's voice comes back through the microphone
  input, brought to speech level. Only when switched on, only after every usual method failed to open (or first, once
  it carried a call on this phone; once it failed here it is not tried again until the setting is switched off and on),
  never on the test line or with a headset. It is switched off at the end of every call, when a headset connects, when
  the client's voice stops going in for 5 seconds (the call goes on as before), whenever the helper starts, and by the
  app over adb when a call starts without a helper; the main screen says so when nothing could check it. Only what
  Tether itself switched on is ever switched off (its marker in `/data/local/tmp`), as with Samsung's other keys.
- The link log, the self-test (`inject:callfwd`, with the setting on), the problem report and the link status
  (`helper.method` and `capture` `callfwd`) name the mode. No client change is needed: the iPhone and Tether Client
  show the new method name as they get it, and `audio.uplink` keeps their microphone on while the mode carries the call.

### Calls

- **Link › Test your first call** on iPhone and Android Client shows the current call setup and guides you through
  checking locked-screen ringing and audio in each direction. Confirmed checks stay on the client for the current pairing;
  thanks @ashkanRmk.

### Messages

- Tether Client for Android detects one-time verification codes in incoming SMS (#51). Tap **Copy code** in a
  conversation or from its notification to copy just the digits, including codes written with Persian or Arabic-Indic
  digits; Android 13+ hides the copied code in its clipboard preview. It finds the same code as the iPhone (one set of
  examples in `protocol/vectors.json` holds both); thanks @ashkanRmk.
- One-time codes on both apps: "OTP:482913" (no space after the colon) is found, and an English keyword inside another
  word ("pin" in "shipping", "code" in "postcode") or a number after a "+" or a currency sign no longer counts as a code.

### The iPhone app's look on iOS 26 and 27

- The iPhone app is built with the newest Xcode and iOS SDK (it was the iOS 18 SDK: an app linked against an older SDK
  keeps that SDK's look on newer systems). On iOS 26 and 27 it now has the system's current look (the floating tab bar,
  the glass buttons); iOS 16 to 25 look as before. It is still one IPA for iOS 16 and later. CI builds the app with the
  runner's default Xcode and with the newest one, and the release fails if the IPA's SDK is older than iOS 26 (#73, thanks @ppouria).

## Original project 1.3.3 — 2026-12-01

### Calls like a SIM's

- Calls through Tether are listed in the iPhone Phone app's Recents by default, as a SIM's calls are (the switch in
  Link › Numbers in other apps turns it off; an "off" set earlier is kept). Tether Client's calls go into the Android
  phone's call log too (Android 11+).
- **Copy contacts to this iPhone** (Link › Numbers in other apps, off by default): the Android phone's contacts go into
  a "Tether" group in the iPhone's Contacts and stay up to date, so the Phone app's Recents, Siri and caller ID show
  names as with the SIM in the iPhone. Numbers already in your own contacts are left out; only copies Tether made are
  ever changed, and switching it off deletes exactly those. iPhone only (Tether Client reads the Android phone's
  contacts in its own Contacts tab).

### Carrier codes (USSD)

- The iPhone's **Keypad** sends a carrier code such as `*100#` as a carrier code on the chosen SIM: dialed as a call,
  it ran on the Android phone's own screen and no answer reached the iPhone. Codes from the Keypad and Link › Phone
  tools open a conversation sheet with the carrier's answers and, while the carrier's menu is open, a field for your
  choice (`ussd.reply`) and Cancel (`ussd.cancel`); the iPhone had no way to answer a menu (Tether Client already had).
- Dialed carrier codes (for carriers that refuse Android's background USSD) are faster and keep their menu: an answer
  shown with its OK / Send button is taken at the first screen read (it waited for a second, ~3 s more each time),
  the check for leftover dialogs before dialing reads the window list (0.1 s) instead of the screen (~3 s), and the
  Android phone's screen stays on (dimmed, at most 2 minutes) while a menu waits for your reply: on a locked Samsung
  the screen went off 10 s after the menu showed and Android cancelled the menu with it.

### Messages

- Long conversations no longer open on a blank screen: the iPhone draws the newest 150 messages (estimated row heights
  of a lazy list put the bottom far past the real end when bubbles differ a lot in height), and **Show earlier
  messages** at the top adds 150 more.
- **Read All in plain sight**: while texts are unread, the iPhone's Messages list starts with "N unread · Read All",
  and Tether Client has a **Read all** button beside the search field (it had none). Both ask first; then every
  conversation is read here, on the Android phone and on the other devices (it was only in the iPhone's Edit menu).

### Call audio

- On phones where Tether cannot put the client's voice into the call (no inject method opens, e.g. Galaxy A22 / A14:
  the phone's own microphone carries the call), the Android phone now tells the iPhone and Tether Client not to send
  their microphone (`audio.uplink`, protocol §5). They used to send it anyway and the phone dropped it: half the
  Bluetooth traffic of a call for nothing, and with Bluetooth tethering on the link stalled for seconds (#64).

### Link stability

- The Android phone app crashed when a GATT notification was longer than 512 bytes (the iPhone had negotiated an MTU
  above 515 after a reconnect): GATT pieces are now at most 512 bytes in the phone app and Tether Client, and a
  notification Android refuses closes that link instead of the app (seen on the owner's A54, 2026-11-30, mid-call).
- After opening L2CAP failed, the iPhone stayed on the GATT fallback for the whole session (50 minutes that night,
  and a call over it broke twice with `authFailed`). It now tries L2CAP again after 1, 2 and 5 minutes, never during
  a call (`TetherLink.setCallsUp`). Tether Client keeps its GATT fallback until the next connection (not ported yet:
  never run on a real second phone).

### Android phone

- The Bluetooth L2CAP listener is reopened until it works after it died (1, 2, 5, 10, 30 s, then every minute); it
  used to try once and stay closed until the service restarted. Meanwhile clients link over GATT at once (#61).
- Conscrypt 2.10.0 (TLS of the wireless-debugging connection that starts the audio helper; #60).

### Docs

- Install guide (English, Persian): SideStore's "403 Forbidden" / "Unparseable format" at sign-in and what to do (#63).

### Examples

- The Kotlin example builds with Gradle 9.9.3 (#60).

## Original project 1.3.2 — 2026-11-29

### Android phone: a clearer main screen

- Setup goes one step at a time: a progress bar, the next step with a short explanation and its one button at the
  bottom, the other steps as a list with ticks, and **Later** (Home then shows **Finish setup**). Settings is reachable
  from the first step, for the language (#40, thanks @amirhesamabdi).
- Home shows the status first (ready for calls, linked, waiting, not paired) and, as banners with their fix, what stands
  between the phone and call audio. Then **Keypad and recent calls**, the paired devices and call audio as two values,
  **This phone** (each SIM's carrier, network type and signal, and the battery), the microphone setting, the version and
  a link to the project on GitHub (#40).
- Pairing, Settings and **Help and diagnostics** are their own screens. Pairing shows the QR code with its countdown, the
  paired devices with Unpair, and a short success screen when a device pairs. Settings has the microphone choice with
  clearer names (**Kept out of the call**, **Muted**, **Left on**), the call-screen switch, updates, and **Language**
  (the phone's, English, Persian or Turkish; Tether also appears in Android 13's per-app language list). Help and diagnostics has
  the audio helper, Wireless and TCP debugging, the self-test, the link log, the problem report and links to GitHub.
  Nothing of the old screen is gone; the guides name the new places (#40).

### Android client

- Microphone capture during a call now waits for the foreground service's microphone promotion to succeed, retries
  from a visible screen when started from the background or after granting permission mid-call, and keeps one recorder
  through cleanup (#54, thanks @Shabdin-A).

### Tests

- iPhone UI tests (`ios/TetherUITests`, the TetherUI scheme): the real screens driven in the Simulator with the demo
  data, every tab and the flows people use (opening a conversation, search, selection, a bubble's menu, compose,
  contacts, Recents, the Keypad and the call screen, the Link tab, pairing, the problem report, call links, Persian).
  Run by `tools/test-all.sh` and CI.
- Android phone Hub end-to-end tests (`HubCallsTest`, `HubTextsTest`, `HubContactsTest`, `HubSyncTest`, `HubToolsTest`),
  data-layer repository tests (`SmsRepoTest`, `ContactsRepoTest`, `DeviceRepoTest`, `ListsRepoTest`), expanded
  helper, Android client and iPhone app / `TetherCore` unit tests, a feature-to-test map (`protocol/features.json`,
  checked by `tools/check-features.py`), and monotonic line-coverage floors (`tools/coverage-floors.json`, checked by
  `tools/check-coverage.py`).
- Screen tests for both Android apps, on the JVM (Robolectric, no emulator) in the existing unit-test tasks: every
  screen in both manifests opens in English, Persian and Turkish without a crash, and the phone's main screen, dial
  pad, call screen, call and missed-call notifications and every tab and sub-screen of the Android client are driven
  tap by tap, including a tap on a conversation opening it, link colours in sent texts (#34) and a refused call
  notification (#43).
- `tools/device-test.sh --ui` checks the Android phone's own screens on the test line in one command: answer from
  the notification, the call screen's buttons, Mute, keypad tones, call waiting (Hold and answer, Swap), both calls
  ended, the dial pad. Buttons are found in every app language; skipped when the phone is locked. Swap is checked
  by Telecom's active call (both test calls look the same on screen), and the `fake_end` hook ends the newest test
  call still up, so with call waiting a second use ends the other one (it used to leave it up and still say "ended").

### iPhone

- Active calls are reconciled when `call.list` arrives after a reconnect so calls that ended while the link was down no
  longer keep extensions limited to in-call message sizes.
- Messages: tapping a conversation opens it again. Since 1.3.1 the list kept its selection mode switched on, so a tap
  selected the conversation instead of opening it.
- Call links (`tel:`, `tether://dial`): the confirmation question shows again (a pairing confirmation alert on the same
  view had hidden it).
- Favourites: tapping ⓘ now opens the contact details instead of dialing.
- Keypad: tapping Call now reliably opens the call screen (its presentation state is tracked directly).

### Languages

- Turkish (Türkçe) in the Android app, the Android client and the iPhone app, best effort: a string not yet
  translated shows in English. App names stay untranslated. Section titles in capitals follow the screen's language,
  so Turkish gets "İ" (#39).

## Original project 1.3.1 — 2026-11-29

### Android phone

- A call that ended could come back as a call "still going" for hours: a call event Android delivered just after the
  call's removal registered it again under a new id. The phone then kept its call notification or the "No call audio"
  notice, counted a call in the status, and kept trying to start the audio helper. Ended calls are no longer re-added,
  late events for them are ignored, and any call Android itself no longer lists is ended.
- The phone's own call screen, for calls on the phone itself (answered or dialed there, or with no client linked):
  **Mute**, **Keypad** (tones), **Hold** / **Resume**, the call's duration, and the audio route (**Speaker**, or with
  Bluetooth one button for phone, speaker and Bluetooth); the screen goes dark at the ear on the earpiece. A call
  bridged to a client keeps Speaker and End and now says which device it is on.
- Several calls: the screen and the call notification show the ringing call, else the active one (before, the first
  call Android listed: possibly the held one or one that had just ended); call waiting offers **Hold and answer**,
  **End and answer** and **Decline**; with a call on hold, **Swap**. A declined waiting call no longer leaves its
  Answer / Decline notification behind.
- A call dialed on the phone itself opens the call screen at once; Telecom's "show the call screen" opens it too; a
  call that waits for a SIM ("ask every time" in another dialer) shows the SIMs to choose from. Decline and End in the
  call notification no longer open the screen.
- Carrier codes dialed in another dialer (`*123#`, Telecom ends them with `DIALED_MMI`) no longer open Tether's call
  screen or notification over the phone's own answer.
- Dial pad and recent calls (**Keypad and recent calls** at the top, `tel:` links, other apps' dial buttons, "show the
  call log"): one Call button per SIM, voicemail on a long press of 1, carrier codes sent with their answer shown,
  dialer secret codes (`*#*#…#*#*`). Before, it was a bare number field.
- Missed calls: Tether, as the default phone app, now posts the missed-call notification itself (new **Missed calls**
  channel) with **Call back**; opening the recent calls marks them seen.
- Android 14+: the Setup card asks for full-screen notifications when Android has not allowed them (without them an
  incoming call on the locked phone shows only a notification).
- The call volume Tether lowers during a bridged call is put back even when the app's process ended during the call
  (an update, a crash); before, later calls on the phone itself stayed at the lowest volume.

### iPhone app: Messages and Contacts (thanks @ppouria)

- Messages › **Edit** has **Select Messages** (with Select All): mark the selected conversations read or delete them
  (from the Android phone too); **Read All** marks every text read (missed calls keep their badge); and an **Unread**
  filter shows only unread conversations. Swiping a conversation the other way from Delete marks it read (#45).
- Touch and hold a message: **Select Text** copies any part of it; **Forward** puts it into a new text; **Select**
  picks several messages to delete (from the Android phone too), copy or forward together (#46).
- Reaction texts (`Loved “…”`, `Reacted 🎉 to “…”` and their removals, in Apple's English wording) show as reactions
  on the message they quote; one that matches no message stays a normal text. Double-tap a message, or touch and hold
  it › **React**, to send one of six reactions. SMS has no reactions, so it is sent as that text; a confirmation says
  so and about how many SMS it takes. Deleting a message deletes the reaction texts shown on it (#41, #48).
- Contacts › **+** › **Import from iPhone** adds this iPhone's contacts to the Android phone. iOS asks what the app may
  read (all contacts, or on iOS 18 only chosen ones); contacts whose number (or, without one, e-mail address) the
  Android phone already has are skipped. Names, numbers and e-mail addresses are copied, one `contact.add` at a time,
  over the link only. Google contacts are included when the account syncs contacts on the iPhone (#42, #47).
- No wire change. The Android client: it already selects conversations, texts and part of a text; Read All, the
  Unread filter, forwarding and reactions are not in it yet (these pull requests were for the iPhone). Contact import
  is iPhone only: the client runs on an Android phone, which has its own Contacts app and accounts.
- Call audio on a phone where no inject method opens (a Galaxy A14 4G: no Telephony Tx output, no call-audio
  interception API): the phone's own microphone was still muted with Samsung's key in the default setting, so the far
  end heard nothing at all. It now stays on in such calls, so the far end hears the phone's own microphone (#34).
- Call audio on Qualcomm phones other than Samsung's, and on unknown chips: the voice-call stream is no longer muted
  during a bridged call. In a call Android caps every other sound by that volume, so the iPhone's voice went into the
  call at zero with every inject method (a Honor 200 heard `policy_mix` in its self-test and nothing in bridged calls).
  The phone's earpiece is held at its lowest call volume instead, as on Samsung's Qualcomm phones (#37).
- Android phone and Android client, link log: a link that ends with "framing: zero-length record" now says what
  surrounded it (the record before it, how many of the waiting bytes are zero), to tell a zero-filled Bluetooth packet
  from a stream that lost bytes (#50).
- With "Show this phone's call screen while a call is on the iPhone" off, answering or dialing a call from the iPhone
  or the client crashed the Android phone app (a Galaxy A72, Android 14: Android 12+ refuses a call-style notification
  without a full-screen pop-up). The link dropped, the call stayed on the phone and the link came back only after it.
  The call notification is then the plain one with the same buttons, and a refused notification can no longer end the
  app (#43).
- **One silent call no longer takes call audio away for good.** A call whose downlink read only zeros for 6 s marked
  the phone as "gives no call audio", although a far end that says nothing at the start of a VoLTE call gives exact
  zeros too. Now such a call goes back to the phone after 15 s for that call only, the next call is bridged again, and
  the phone is remembered as giving no call audio only after 2 such calls in a row (a call that heard audio sets the
  count back; a reinstall tries again) (#44). Thanks @hffygg.
- The audio helper's row in Setup says why the helper did not start, Start answers in a toast, and while it keeps
  failing the row offers to pair Wireless debugging again (#44). Thanks @hffygg.
- **Carrier codes for carriers that refuse Android's USSD API.** Codes still go through Android's background API
  first (it needs no screen and works while the phone is locked). Once a SIM's carrier has refused it twice in a row,
  and Wireless debugging is paired, that SIM's codes are dialed as the phone's own dialer does and the answer is read
  from the phone's USSD dialog; a carrier menu then stays open and can be answered from the Android client
  (`ussd.reply` / `ussd.cancel`, protocol §5). Never both for one code (#44). Thanks @hffygg.
- **Scheduled texts** (from the Android client): the phone keeps the text and sends it at its time with an alarm, also
  with no client connected and after a restart; a text whose time passed more than an hour ago while the phone was
  off is not sent late but marked "missed". Test clients can never schedule. Exact alarms are allowed through Tether's
  adb at setup (Android 12+) (#44). Thanks @hffygg.
- Bluetooth tethering is also recognised on phones whose Bluetooth tethering interface is `bnep*` or `pan*`, or whose
  Bluetooth service reports `isTetheringOn`; Share VPN then lists that address as Bluetooth. The Wireless debugging
  step in Setup says that it pairs Tether with this same phone, to type the code while it is on screen, and in Persian
  names the English menu items (#49). Thanks @ketabchi-ar.

### Android client

- Scheduled texts: hold Send, pick later today, tonight, tomorrow morning or a date and time; they show as dashed
  bubbles in the chat and in a Scheduled list (send now, change, delete) (#44).
- Chat categories (Personal, Codes, Banking, Other, sorted by sender and content, English and Persian) and folders of
  one's own as chips above the Messages list: arranged by dragging, built-in ones hidden, several chats moved in one
  step; kept on this phone only (#44).
- Reply and Cancel for a carrier menu left open on the Android phone; "Sent" / "Delivered" under texts sent from the
  client; missed calls and texts in their own notification groups; Link's Network, Pairing and Diagnostics as their own
  pages; the full-screen-notification warning only while calls ring in Tether's own call screen (#44).
- Calls dialed from the client play the ringback and the network's announcements from the start of dialing: the
  connection was marked initialized after dialing, which put it back to "new" until the call was answered (#44).
  Thanks @hffygg for all of these.

### iPhone

- No change in the app. Scheduled texts, carrier-menu replies and chat categories came from a contributor without an
  iPhone and are tested on Android only; the iPhone app ignores the new messages and works as before (its menu replies
  still go out as a new code). TetherCore knows them for SDK users and the contract tests: `MsgType.ussdReply`,
  `ussdCancel`, `smsSchedule`, `smsUnschedule`, `smsScheduled`, `UssdReply`, `SmsSchedule`, `SmsUnschedule`,
  `SmsScheduled`, `UssdResult.session`, `StatusBody.PhoneTools.schedule`.

## Original project 1.3.0 — 2026-11-28

### Updates

- Android phone and Android client: **Check for updates** in Help (the client: Link › This phone). It reads the latest
  release from GitHub, offers **Update to 1.x.y**, downloads this app's APK with DownloadManager, checks it against
  the release's `SHA256SUMS` and the installed app's signing key, and hands it to Android's installer, which asks
  before it installs. Optional **Check once a day** (when the app opens). No server and no account; Google Play's
  in-app updates do not apply, Tether is not on Play (#19). The Android client now has the internet permission, used
  only for this. The iPhone app is not changed: SideStore and AltStore already update it from the project's source. Thanks
  @amirhesamabdi.

## Original project 1.2.10 — 2026-11-28

### Call audio and the link

- Android phone, call-audio diagnostics: an error without a message (as on a Honor 200 with Android 16, where every
  self-test row said only `NullPointerException: null`) now names the two code places it came from, in the self-test,
  the link log and problem reports (#37).
- Android phone, call-audio helper: Android's "current application" is no longer missing in the helper's process.
  Some vendors' audio code asks for it; on a Honor 200 (MagicOS 10) every call capture failed with a bare
  `NullPointerException` and the iPhone heard nothing (#37; unconfirmed on that phone).

## Original project 1.2.9 — 2026-11-28

### Call audio and the link

- Link: the Android phone never has two Bluetooth speed requests in flight. A request now waits for the previous
  one's answer (usually ~0.1 s, 1.5 s at most). A Galaxy Note 20 Ultra on 1.2.7 asked for the fast link 0.1 s after an
  unanswered request and lost the link 39 s later (#26).

### iPhone and Android client

- Android client, Messages: links, phone numbers and codes in your own (teal) bubbles are drawn in the bubble's text
  colour, as on the iPhone. In the accent colour they were invisible there, and a text that was only a number looked
  like an empty bubble (#34).
- Android client, calls: answering a call asks Android again for the microphone service. When a call rang with the
  client in the background, Android 14 and later refused it and the client's microphone recorded only silence for that
  call (the link log said `foreground service for a call refused` and `microphone: only silence`) (#34).

## Original project 1.2.8 — 2026-11-28

### Call audio and the link

- Android phone, Samsung phones with a Qualcomm chip (Galaxy A73, A52s): the earpiece is no longer "muted" through the
  voice-call stream during a bridged call. One UI 8 ignores that mute, and a muted stream reads volume 0, so the hold
  that keeps the phone's call volume at its lowest step never noticed that the volume went back up to the user's level
  when the call got its audio: the A73 still played the call loudly (15 of 15) and the far end heard an echo, also with
  **Muted** (#13). Now the volume hold alone quiets the earpiece, and the link log says when it had to lower it again.

## Original project 1.2.7 — 2026-11-28

### Call audio and the link

- Link: the Android phone remembers what it asked of a Bluetooth LE connection for as long as that connection is up,
  not only for one session. When the iPhone restarted its session on the same connection, the phone repeated its
  "balanced" request 0.6 s after the first had been answered; the repeat was never answered, the call's fast-link
  request behind it never applied, and the link dropped 40 s later in the middle of the call (Galaxy A54). A fresh
  connection is no longer asked for "balanced" at all, and the link log says when a request goes out while an earlier
  one is still unanswered.
- Android phone: a client back on a new link during a call keeps the codecs of its earlier link, and its sync
  announces the call's audio again if needed. The phone moved the call to the reconnected iPhone before its sync and
  announced G.711 at 8 kHz while its helper kept capturing at the call's 16 kHz: the iPhone played the rest of the call
  at half speed and the far end got the iPhone's voice at the wrong rate (Galaxy A54, 2026-11-28).
- Android phone: an iPhone or Android client that reconnects during a call it answered or dialed is named as the
  call's owner from the first call state it gets. It used to be told for a moment that its own call was "on" the
  phone, so the iPhone stopped and restarted the call's audio right after every reconnect.
- Android phone: an ended call now tells clients which tone Android's own phone app would play (protocol `tone`:
  "busy", "congestion" for a call the network refused or failed, "ended"), so the iPhone and the Android client can
  play the busy or failure tone instead of the call just disappearing. `tools/dbg.sh fake_outgoing ring-iphone busy`
  and `fake_end busy` end a test-line call that way.
- Android phone, call audio without Wi-Fi (#26): on Samsung phones pulling out the USB cable restarts adb even with
  USB debugging on, and the audio helper stops with it; off Wi-Fi it could not start again, and three calls on a
  Galaxy A54 had no audio at all without a word. Now the Call audio card warns while the cable is in and the phone is
  off Wi-Fi (status `helper.stopsOnUnplug`), the link log says when the cable goes and the helper stops, and a call
  that starts without the helper shows a notification on the phone, "No call audio: turn on Wi-Fi on this phone for
  a moment" (status `helper.noCallAudio`, for the iPhone's and the Android client's call screens). As soon as Wi-Fi
  is back the helper starts at once, without waiting for the back-off of the failed attempts, also without the
  secure-settings permission. Tether never turns Wi-Fi or USB debugging on by itself.
- Android phone, call figures: the link log's call line (and problem reports) now say how many frames of the far
  end's audio held speech (`down speech N frames`), and the link log says so when a call's captured audio had none,
  so a "no sound" call shows whether the other side's voice reached the phone at all.
- Android phone, call audio: a phone that refuses every way to capture a call (`capture NONE`, `startRecording failed`
  for voice_downlink, voice_call and telephony_rx, as on a Realme X with Android 11) no longer keeps the call bridged
  with its own earpiece muted, which left the call silent everywhere. About 3 s into the active call (after the
  existing restart, where one applies) the call goes back to the phone with its earpiece, volume and microphone as
  before, the link log says why, and calls on that phone are not bridged ("blocked") until a system update, a new
  Tether version, choosing the phone's mic setting again, or a self-test that hears the call (#26).

### iPhone and Android client

- Android client: the Link screen with its Network entry is back (it was left out of the redesign), the network
  switches are read again after a reconnect, and another switch's reply no longer clears the one you are waiting for
  (#31, thanks @Shabdin-A).
- Android phone, Setup: when Tether cannot become the default phone app, Setup says why (Android refused it, the role
  is not available on this phone, or Android reported success but another app still holds it) (#32, thanks @Shabdin-A).
- Call audio after a reconnect: a call whose link dropped and came back now sounds right at once. The Android phone
  app 1.2.6 sent its 16 kHz audio as G.711 "at 8 kHz" when it moved a running call to a client that had just
  reconnected; the iPhone played it at half speed and threw away the other half (a Galaxy A54 call of 2026-11-28:
  `drained 8826 ms` of 434 frames, `drift 996668 ppm`), and the phone got half of the iPhone's voice. Both clients now
  play µ-law frames, and send the microphone, at the rate the frames carry (`DownlinkRate`, the link log says so).
- Playout: a gap of more than 2 s (a relink, a new session) or a new `audio.start` during a call starts the arrival
  statistics and the drift estimate again. Before, every frame after such a gap was measured against the clock from
  before it, so the buffer never adapted to the link again for the rest of the call.
- Busy and failed calls: when the Android phone reports that a call ended busy or that the network failed it (protocol
  `tone`), the iPhone and the Android client play the busy tone (425 Hz, 0.5 s on / 0.5 s off) or the congestion tone
  (0.2 s / 0.2 s) for 3 seconds and show **Busy** / **Call failed**, then end the call. Ending the call stops the
  tone at once; a new call does too. Before, the call just disappeared.
- Call screen: **No call audio: turn on Wi-Fi on the Android phone for a moment** while the phone's audio helper is
  stopped and cannot start without Wi-Fi (status `helper.noCallAudio`, or a stopped helper with `why` "wifi"), so a
  call is no longer silent without a word (#26). The Link tab (iPhone) and the Phone card (Android client) also warn
  when unplugging the USB cable would stop call audio (`helper.stopsOnUnplug`).
- Call figures: the iPhone's and the Android client's call line now counts the far end's speech frames
  (`speech N frames`), so a "no sound" report shows whether speech arrived at all.

## Original project 1.2.6 — 2026-11-28

### Call audio and the link (#13, #14, #25, #26, #29)

- Android phone, call audio: when the interception API's uplink does not open in a call (or opens routed somewhere
  other than the call), Tether now tries every other way into the call before giving up: `telephony_tx` (in-call
  music, also as a low-latency track where the normal one is sent elsewhere or gets no route) and, when neither opens,
  `policy_mix`, each checked for where Android routes it. A `telephony_tx` track for which the phone reports no route
  at all is used only when nothing else is routed to the call, as 1.1.0 used it; the capture's wait for the interception API no longer uses up the injection's; the
  self-test's saved method comes first but no longer alone. On a Redmi Note 10 5G (MediaTek) 1.2.5 opened no injection
  at all ("method -", 1076 of 1126 uplink frames dropped) where 1.1.0 had worked. A track the phone stops taking
  during the call is replaced by the next method. The `call audio path:` line, and the call figures the iPhone keeps
  (`inject …`), say which method was used, what was tried before it and why (#14).
- Android phone, call audio: the link log says when the phone takes the injected voice clearly slower than real time
  (`taken at about 14768 Hz instead of 16000 Hz`, as on a Poco X3 Pro whose far end heard nothing): the phone is then
  probably not sending it into the call. Problem reports now also carry the audio system's own log lines about the
  call's paths (mixer paths, use cases, voice PCM devices, vendor keys and mutes) and the voice-call volume (#14).
- Android phone: the call volume is put back to its lowest step whenever it rises during a bridged call (a phone may
  set it anew once the call has its audio). It matters most on Samsung phones with a Qualcomm chip (Galaxy A73, A52s),
  where One UI 8 ignores the voice-call mute: the far end hears less of itself through the phone's open microphone.
  The `call audio path:` line shows the volume, and the link log says when it had risen (#13, #25).
- Android phone, Qualcomm phones (Xiaomi, Redmi, Poco, OnePlus, Samsung with a Qualcomm chip): **Muted** mutes the
  phone's microphone through Android again when the call's voice goes in through the in-call music route
  (`telephony_tx`): Qualcomm's audio system then mutes only the microphone, and the Galaxy A73's self-test heard the
  iPhone's voice at full level with the mute on. Each call checks it until it held once and turns it off if your
  voice stops reaching the call. With the other routes the microphone stays on as in 1.2.5. Try it if the other side
  hears an echo of itself (#13, #25).
- Link: the Android phone no longer asks the iPhone for a slower Bluetooth connection within 35 s of its previous
  request, and never sends the same request twice in a row. On a Galaxy A73 every "balanced" request sent 9–15 s
  after a call's start went unanswered, and the phone dropped the link 40 s later (Bluetooth status 34): in the middle
  of the next call when it came soon, which looked like "audio stops when the screen locks" (#13).
- Android phone: a bridged call now waits up to 10 s for its iPhone or Android client when the link drops mid-call
  (it came back in about 6 s each time on the Galaxy A73) instead of handing the call to the phone's loud earpiece
  for those seconds; the link log says so (#13).
- Android phone, call audio without Wi-Fi (#26, #29): Android turns Wireless debugging off when the phone leaves
  Wi-Fi and, with USB debugging off too, stops adb and the audio helper with it (a process started over adb cannot
  leave adb's process group), so calls had no audio until Wi-Fi was back. The Call audio card now says when the helper
  would stop with Wi-Fi and offers **Turn on USB debugging** (with it on, the helper keeps running without Wi-Fi;
  checked on an Android 13 emulator), and says plainly when the helper cannot start because the phone is not on
  Wi-Fi, pointing to TCP debugging. The iPhone (Link › Audio helper) and the Android client show the same notes
  (status `helper.why` / `helper.needsWifi`); without Wi-Fi the app no longer retries the adb launch.

### Calls (#13)

- iPhone and Android client: a short vibration when the other side answers a call you placed (as the system Phone app
  does). It comes once per call, only for calls dialed on that device, and follows the device's own haptics / ringer
  settings (#13).
- Android phone: in the **Call audio** card, **Show this phone's call screen while a call is on the iPhone** can be
  turned off to hide the call pop-up while the iPhone or another client has the call. It is on by default; calls you
  answer or dial on the phone itself, and phones whose calls are not bridged, still show their screen, and the call
  notification stays (#13).

### Android client (#27, thanks @hffygg; #29)

- Android client: **calls in the Phone app**. Link › Calls › **Use the Phone app for calls** (on by default) makes the
  Android phone's SIMs calling accounts of this phone, one per SIM ("Tether · Work"): calls ring in the Phone app with
  its call screen and ringtone, can be dialed from its keypad, contacts and call history, and are logged there.
  Android asks you to turn the accounts on once (**Open calling accounts**); until then, or with the switch off, calls
  use Tether Client's own call screen as before. The call screen can move a call to the Phone app, **Move here** puts a
  call straight into its call screen (handed over as an outgoing call, so the Phone app's history may list it so), a
  missed call that rang there is not notified twice, and the link log says where each incoming call went. Dialing
  through the Phone app from Tether's keypad and opening its call screen need the Phone permission. The protocol and
  the SIM phone's app do not change (#27, thanks @hffygg).
- Android client: a call on another device stays in the notification bar ("Call on another device", **Move here**),
  quiet, until it ends or comes here; Link › Calls says when Android 14+ does not let an incoming call in Tether's own
  screen wake the screen, with a button to the setting (#27, thanks @hffygg).
- Android client: **Recents grouped by day** (a card per day, a direction icon, SIM, duration and time per line, calls
  in a row from one number as one line with a count, a date bubble while scrolling). A long press selects calls (a
  day's heading selects the day) to delete them together; ⋮ on the bar opens the one-call menu (#27, thanks @hffygg).
- Android client: **Messages list** with a thin line between conversations, the date and a round unread count on the
  right, unread conversations in bold and a person icon for numbers that are not contacts. A long press selects
  conversations to mark read, mute, block, delete or call together; the old long-press menu's actions are all there
  (#27, thanks @hffygg).
- Android client: **conversations** with a heading per day (pinned while scrolling), an "Unread messages" line where
  the conversation opens, the time beside each bubble and each line in its own direction (Persian right to left,
  English left to right). A long press selects texts to copy, star or delete together; with one selected, **Select
  text** copies part of it and **Send again** resends one that was not delivered (#27, thanks @hffygg).
- Android client: **Starred messages**: a star beside the Messages search field opens the chats with starred texts and
  each chat's starred texts (searchable); a tap opens the text in its conversation. Stars are kept on this phone only
  (#27, thanks @hffygg).
- Android client: **USSD codes** (Keypad › USSD codes, or a code such as *123# on a call button or dialed in the Phone
  app with Tether's account): choose the SIM, see the carrier's answer, answer a menu with a new code that carries the
  choice (*123# then 2 sends *123*2#), send recent codes again. Uses the existing `ussd.send` / `ussd.result` (#27,
  thanks @hffygg).
- Android client: **low-battery alert** for the SIM phone (Link › Low battery alert, off or 10–50 %, 20 % by default):
  a notification at that level and at every 5 % below it while it is not charging, in its own notification category.
  Texts are now conversation notifications (a shortcut per conversation) (#27, thanks @hffygg).
- Android client: new buttons throughout (ripples, 48dp touch targets, text that wraps, TalkBack labels), tabs with
  icons and a red count badge, round call-screen actions with labels, a round Send button, and icon buttons beside
  the search fields (#27, thanks @hffygg).
- Android client: the keypad is centred on wide phones and its digits sit in the middle of their keys (Galaxy S26
  Ultra); the call screen's keypad too (#29, #27).
- The iPhone app does not have the Recents, Messages, Starred and low-battery changes above yet; the Phone-app calling
  accounts are Android only (CallKit already rings in the iPhone's own call screen). USSD is on the iPhone under
  Link › Phone tools.

### Texts, docs and switches

- Android phone: a multipart SMS is marked sent only after every part reports success, even if callbacks arrive
  out of order. If a part fails, both clients receive that part's error.
- Docs: an interactive Persian installation guide (`docs/fa/install.html`: pick your phones, step checklists with saved progress, an error finder), thanks @sajjadmrx (#28). It is one self-contained dark page that loads nothing from other sites.
- Android phone, mobile data switch (#14): the state is read from the phone service for the data SIM, then that SIM's
  own setting (`mobile_data<sub>`), then the global one. Some dual-SIM phones on custom ROMs (Poco X3 Pro) never
  update the global setting, so data turned on from the iPhone kept showing off. After a switch the reply waits up to
  3 s for the new state.

- Coming from 1.1.0: uninstall the 1.1.0 Android app first (1.2 APKs are signed with the project's release key), then
  pair again.

## 1.2.5 — 2026-11-25

- iPhone: Tether sets its CallKit provider up again when iOS restarted its call service under the running app. Until
  now every call then failed until the app was force-quit: calls dialed on the iPhone ended at once ("unknown call
  provider") and incoming calls rang but CallKit never activated their audio (no microphone, no sound). Tether checks
  this whenever it comes to the front, after an audio-system reset and on a refused request, then tries once more;
  the link log says `CallKit: … provider set up again`. The Android client uses Android's Telecom and is not
  affected (#18, thanks @arashfarahani).
- Android phone, Qualcomm phones whose audio configuration wires `incall_music_uplink` without an `afe-proxy-playback`
  mixer path (seen on a Redmi Note 8 with a custom Android 16): the iPhone's voice is now sent into the call through
  the in-call music route (`telephony_tx`). The interception API's uplink went nowhere there (the HAL logged "unable
  to find path 'afe-proxy-playback afe-proxy'"), so the other side heard only what the Android phone's own microphone
  picked up, and only when it lay close. The self-test and the in-call check read the same proxy and reported the
  voice as reaching the call. Tether reads the vendor's mixer configuration once, never injects through the
  interception API there (not even when an earlier self-test chose it), and says why in the link log (#18, thanks
  @arashfarahani).
- Android phone, Qualcomm without a maker's microphone switch (Xiaomi, Redmi, Poco, OnePlus, Samsung with a Qualcomm
  chip and others): **Muted** no longer uses Android's microphone mute. Its audio system mutes the whole uplink with
  it, the iPhone's voice included, while the in-call check still heard that voice and remembered the mute as safe: the
  other side heard nothing (Redmi Note 8; perhaps also #14 on a Poco X3 Pro). The phone's microphone stays on there,
  the Android app says so in orange under **Muted**, the link log and problem report give the reason, and the
  self-test no longer tests that mute. The iPhone's Link tab already shows **In this call: Microphone on** (#18,
  thanks @arashfarahani).
- Android phone: switching between **Off during calls**, **Muted** and **On** keeps what this phone showed of the
  redirect modes. Before, every switch forgot it, so the next calls tried a mode known to fail again, each with a few
  seconds of silence and a late uplink for the rest of that call. Choosing **Off during calls** again while it is
  chosen, or the self-test, still tries them anew (#18, thanks @arashfarahani).

## 1.2.4 — 2026-11-25

- Coming from 1.1.0: uninstall the 1.1.0 Android app first (1.2 APKs are signed with the project's release key), then
  pair again.
- Link: an iPhone app suspended in the background now finds its way back when the Android phone closed the session or
  Tether restarted there (an update): it answers every wake at once and sets a new session up when the phone's
  service changed or a wake finds none, and the Android phone wakes a paired iPhone every 3 minutes while there is
  no session. Before, with Bluetooth tethering on, the app could stay unlinked until it was opened (21 minutes seen).
  Every wake is now in the link log, with why one could not be sent.
- Android phone, Samsung with a Qualcomm chip (Galaxy A73 and others): Tether no longer writes Samsung's call keys or
  switches calls into a redirect mode there. On a Galaxy A73 (Android 16) they left the phone's voice channel busy,
  so call audio and even calls on the phone itself stayed silent until a reboot (#13). Redirect modes are no longer
  tried automatically on any Samsung; vendor keys are written back at helper start only if Tether set them; a phone
  remembered as giving no call audio is tried again after a Tether update; the notice says to restart the phone once
  if its own calls have no sound.
- Android phone: real calls and texts always reach the iPhone and other clients, even while a debug test filter is on,
  and that filter switches itself off after 30 minutes (a forgotten one let a call dialed from the iPhone run silent).
- Android phone: **Help › Send a problem report** shares one `.txt` file (or copies it) with what is needed to find
  any problem: device and Android / One UI version, setup steps, link, Bluetooth and tethering state, the SIMs' network
  and signal, call-audio settings and self-test, the link log and the app's log. Phone numbers, names, message text,
  e-mail, addresses and keys are removed. It also holds call-audio diagnostics from the helper (audio mode, the
  interception API, each active recording with Android's `isClientSilenced`, routes, selected `dumpsys audio` /
  `media.audio_policy` lines), taken now and automatically when a call's path looks dead and at the end of every
  bridged call (the last three are kept), to tell a silenced recording from a phone that gives no call audio (#13).
- Tether Client: **Link › Send a problem report** with the same format (device, setup, link, the phone's status
  without numbers or names, playout and microphone state, link log, app log).
- Issue forms and docs ask for the problem reports instead of pasted logs.

- Design rules for both apps (dark first, the teal accent, palette colours only, English and Persian) in CONTRIBUTING.md,
  checked by `tools/check-guardrails.py` in CI: raw or off-palette colours fail the build, and a pull request may not
  change the palette, icons, app names, ids, signing, workflows or the checks. The new pairing screens use the app's
  own teal and dark cards.
- iPhone: a redesigned first-run Link screen (connect card, numbered steps), a scanner that explains a missing or
  refused camera, and a clearer manual code entry (#17, thanks @ashkan0033).
- iPhone: Link › **Send a problem report** builds one text (device, setup and permissions, link, call audio, the Android
  phone's last status, the link log, the app's events) and shares it as a .txt file or copies it. Phone numbers, e-mail,
  names, Bluetooth and IP addresses, IDs and keys are removed before it leaves the app.
- Contributing: pull request rules (one topic, keep the project's name and ids, never break installed apps, CI changes
  on their own); `main` now requires all CI jobs to pass and a maintainer's approval before a pull request is merged.

## 1.2.2 — 2026-11-25

- Android phone: a call answered or dialed on the Android phone itself (its screen, a headset or a car connected to it)
  stays on that phone. Before, with the iPhone linked, its audio went to the iPhone and the phone's own earpiece and
  microphone were muted, so the call had no audio where it was taken (#13). The iPhone shows such a call as on the
  Android phone, with **Move here**.
- Android phone: when its software gives Tether no call audio (the call's sound reads as silence, as on a Galaxy A73
  with Android 16, #13), the call goes back to the phone itself within seconds instead of staying silent on both ends,
  and later calls are not bridged on that firmware. The iPhone, the Android client and the phone app say so
  (`helper.audio` "blocked"); a system update or a self-test that hears the call turns call audio back on.
- iPhone: the renewal note says to refresh the app in SideStore, AltStore or Sideloadly (it named a developer script).
- Android phone: Call audio › **Link log** shows the link log with Share and Copy (headed by the app version, phone
  model and Android version), so a bug report no longer needs a computer and adb.
- Coming from 1.1.0: uninstall the 1.1.0 Android app first (1.2 APKs are signed with the project's release key), then
  pair again.

## 1.2.1 — 2026-11-25

- Android phone: a redirect audio mode whose effect on the uplink cannot be checked (the phone gives no uplink capture,
  common on custom ROMs) is no longer kept for the call, and no other untested mode is tried on later calls. Before, the
  first one or two calls on such a phone could leave the other side hearing nothing of the iPhone (Poco F3 and
  Poco X3 Pro reports, #14).
- Coming from 1.1.0: uninstall the 1.1.0 Android app first (1.2 APKs are signed with the project's release key), then
  pair again. Everything new in 1.2: see 1.2.0.

## 1.2.0 — 2026-11-25

### Call audio on the Android phone

- The phone's own microphone is kept out of bridged calls fully automatically: the default setting tries a redirect
  audio mode, then the phone maker's own microphone switch (Samsung's tx key, MediaTek's UL mute; never Android's
  general mic mute), then leaves the microphone on, each step checked during the call and remembered per phone model.
  A redirect mode whose effect on the uplink could not be seen is no longer used on later calls (#15); where the
  uplink cannot be checked at all, only Samsung's key (verified on real calls) stays on.
- The call's audio paths open only once the phone is in a call's audio mode (on outgoing calls that can take seconds of
  dialing): no fall-back to older methods for that, and no restart loop (at most one restart, never over the
  self-test's choice) (#15).
- The iPhone's voice goes into the call only once it is connected: nothing piles up while dialing.
- With Bluetooth tethering on: frequent hold-ups get a larger uplink cushion (60 ms instead of 45), and what a long
  stall delivers late is dropped at once instead of delaying the call for a minute.
- Samsung phones with a Qualcomm chip (Galaxy A71, A73, Fold) also mute the voice-call stream, so the earpiece is silent
  even where Samsung's keys do nothing (#15). The `telephony_tx` path is checked to be routed to the call, and built
  without a low-latency track some Qualcomm phones refuse (#15).
- Hang-up no longer waits for blocked audio reads; start, stop, the mic setting and a new helper session take one lock
  (#15).
- Diagnostics for "no audio" reports (#13, #14): the Link log says when the downlink capture delivers nothing or only
  zeros, when the phone takes nothing from the uplink injection, when the injection is not routed to the call, and how
  long the paths waited; the self-test's rows say the same.

### iPhone

- iPhone: the microphone permission is asked for once the app is paired and again when a call starts; a refused or
  silent microphone is shown on the call screen, in the Link tab and the Link log, and "Your voice in the call" no
  longer says it reaches the other side then (#14).
- iPhone call audio: the microphone is sent only once a call is connected (not while an outgoing call dials); a
  stall's backlog (Bluetooth tethering) plays late and drains in the pauses instead of losing speech; interruptions
  and media-services resets bring the audio back; CallKit callbacks run in order; a speaker choice made while
  connecting is kept; the render-thread flags use a heap-allocated lock (#15).
- iPhone link: renewing a pending connect no longer leaves the link waiting on the cancelled one (#15).

### Android client

- Android client: a malformed `sync.ids` page no longer deletes local rows (#11, thanks @Shabdin-A).
- Android client: the same playout stall handling as the iPhone (a stall's backlog plays late and drains in the
  pauses, cut only beyond 0.8 s; a stall's burst no longer holds the buffer deep).
- Android client: the microphone is sent only once a call is connected (not while dialing), and a refused permission, a recorder that does not open or one that delivers only silence for 6 s is shown on the call screen and the main screen and in the Link log; the permission is asked for again when a call starts (#14).
- Android client: content no longer goes behind the navigation bar, text fields stay above the keyboard, call-screen buttons share the width evenly (#12).

### Platforms

- The phone app installs on Android 8.0 and 9 (was 10): the link runs over GATT there (no L2CAP channels; the phone
  answers the PSM read empty, so the iPhone and the Android client go straight to GATT), texts, contacts, call log and
  call control work, the default phone app is requested through Telecom, a call's direction comes from its first
  state. No call audio before Android 11: the status field `helper.audio` ("unavailable") is now shown on the
  iPhone in Link › Call audio. Hotspot and Bluetooth tethering switches are reported as unavailable before Android 11.

### Developers

- SDK guides: a "Writing a client" checklist for the 1.2 rules (two pairing-code forms, an empty PSM means GATT, the
  microphone only once a call is active, `status.helper.audio`, audio stalls); the examples show the QR link form.
- CONTRIBUTING.md: what "done" means (every doc, translation, SDK page, example and the other client app updated with
  a change) and why no personal Apple or signing account may appear in the repository; the pull request checklist
  asks for both.

### Install, pairing and first run

- Release APKs are signed with the project's own release key (fingerprint in docs/RELEASING.md). The 1.1.0 APKs were
  debug-signed: uninstall the 1.1.0 app before installing 1.2.0, then pair again.
- Install without building: an AltStore / SideStore source for the iPhone app (`releases/latest/download/altstore.json`),
  a step-by-step install guide (docs/INSTALL.md) with SideStore, AltStore, Sideloadly and TrollStore, an FAQ, a
  complete Persian guide (docs/fa/), and release notes that say which download goes on which phone.
- Pairing QR code is now a `tether://pair?c=…` link: the iPhone's Camera app offers to open it in Cellular, which asks before pairing. Old `tether1:` codes still work everywhere; the Android app can show the old code for 1.1 iPhone apps.
- First-run guides: numbered Setup steps with plain instructions on the Android phone (incl. the one-time wireless-debugging pairing), a Set up section on the iPhone's Link tab, and pairing steps in the Android client (English and Persian).

## 1.1.0 — 2026-11-23

### New features

- iPhone Link tab › Phone tools: send carrier codes (balance etc.) on a chosen SIM and read the answer, "Find phone"
  (rings the Android phone on the alarm stream for up to 30 s) and a ringer mode picker. New optional messages
  `ussd.send` / `ussd.result`, `phone.find` / `phone.finding`, `ringer.set` / `ringer.result`, and `tools`, `ringer`,
  `dnd` in `status`; the section is hidden when the Android phone does not report `tools`.
- Phone numbers are shown grouped like phones show them ("+98 912 345 6789", "+1 (555) 010-0001"), on the
  iPhone's keypad as you type, in Recents, Contacts, Messages, the call screen, CallKit and notifications, and on
  the Android phone's call screen. National numbers follow the SIM's country (new optional `country` per SIM in
  `status`). Short codes, USSD codes and names are left as they are; what is dialled, stored and searched is unchanged.
- **Android client** (`android/client`, "Tether Client"): a second Android phone (Android 10+) as a Tether client,
  like the iPhone app: QR pairing, the link with the iPhone's reconnect rules, calls as self-managed Telecom calls
  (Bluetooth headsets and car kits) with Opus audio both ways, keypad, Recents, Contacts and Favourites, Messages,
  notifications, the Link screen and switches, `tel:` links. Tested against a simulated Android phone only so far.
- iPhone: call numbers from other apps. `tel:` links (as the iOS 18.2+ default calling app, paid accounts only),
  the `tether://dial?number=` scheme, a "Call a Number" Shortcuts / Siri action that also finds a number in text,
  and optional call-backs from the Phone app's Recents. Links always ask before dialling; service codes and
  extensions are kept.
- Calls on Bluetooth headsets and car kits: an **Audio** menu on the call screen (iPhone, Speaker, each accessory)
  moves the call there and back, routes chosen on the system screen, Control Center or in the car are followed,
  the speaker button follows the real route, and the call audio rebuilds itself when a hands-free microphone
  changes the sample rate instead of going silent. Route changes are listed in the Link log.
- A "Calls paused" notification when the app is closed while running; docs on what happens when it is swiped away.

### Developer platform

- Swift SDK: TetherCore can be added to any package with `.package(url: "https://github.com/amirwmr/tether",
  from: "1.1.0")` (root `Package.swift`). Everything except the Bluetooth client builds and passes its tests on
  Linux (swift-crypto in place of CryptoKit, a portable lock, a regular-expression fallback where NSDataDetector does
  not exist); the package builds for iOS, macOS, tvOS, watchOS and visionOS. DocC documentation with four articles,
  public initialisers for every message body, `TetherPrivateKey`, `SyncBody.codecs` / `client`, and two examples:
  `examples/swift/Loopback` (a whole session in memory, macOS and Linux) and `examples/swift/MacCentral` (a Mac
  Bluetooth client). See docs/SDK-swift.md. The iPhone app's behaviour is unchanged.
- Kotlin/JVM library `com.github.amirwmr.tether:tether-core` (JitPack or `publishToMavenLocal`): the protocol
  core now builds as a plain JVM 17 library for desktops, servers and Android, with Dokka API docs, a command-line
  example (`examples/kotlin-jvm`) and docs/SDK-kotlin.md; MediaCodec Opus moved to `android/core-android`.
- Extensions: developers can add features on top of the link without forking the apps (protocol §7,
  docs/EXTENDING.md). Extension messages use the reserved `x.<reverse-dns>` namespace; each side announces what it
  speaks in `caps` (in `sync` and `status`), the highest common major version is used, and older apps neither send nor
  receive anything new. Registries in TetherCore and the shared Android core route only extension types (never a core
  one), cap sizes (16 KiB, 2 KiB during a call) and rates (20/s), answer an unknown extension request with
  `error {t, code}` and switch off an extension that keeps failing. Built in on every side: `x.tether.echo` (round
  trip, clock offset, transport); `tools/dbg.sh ext` / `ext_echo`, and a Developer row in Debug iPhone builds.
- Releases: one version in `VERSION` for the Android apps (versionName / versionCode) and the iPhone app;
  `tools/release.sh <version>` updates it, the CHANGELOG and tags; a tag builds a GitHub Release with the A54 and
  client APKs, an unsigned iPhone IPA, SHA256SUMS and build provenance attestations. CI keeps debug-signed APKs of
  every push to main. See docs/RELEASING.md.
- The Android phone's protocol and codec code moved to a shared module (`android/core`) used by both Android apps.

### Calls and audio

- Call audio, uplink (the iPhone's voice to the far end): no voice frames are thrown away any more. The Android
  phone's helper kept 8 frames and dropped the oldest when full, plus a frame whenever 2 stayed queued for a second:
  5-7 % of the iPhone's voice was lost on real-iPhone test calls (42-54 dropped and 13-17 trimmed of ~975 frames). It
  now keeps up to 1 s, steers the delay ahead of each frame (queue plus inject track) to what the recent Bluetooth
  hold-ups and the track's mixer need (5-60 ms), and corrects it where it cannot be heard: quiet frames are cut or
  repeated, and only without a pause for 0.5 s is speech sped up or slowed down by at most 3 %. Clock drift of
  ±2 % is absorbed the same way. Real-iPhone test calls: 0 frames lost; the call statistics show what was cut,
  added, sped up or slowed, the delay ahead and its target, and the capture's and track's sample clocks.
- The uplink starts when the Android phone's audio path is open: frames the iPhone sent before (0.3-1 s while the
  interception API waited for the call's audio mode; it is now polled every 30 ms instead of 150 ms) only delayed the
  first words; they are no longer forwarded.
- Call audio: the Android phone no longer throws away far-end voice when its capture delivers in bursts (its delay
  guard trims only standing delay and only audio already buffered: 1.3 s lost per 6.5 s test call before, 0.07 s
  after). The iPhone's playout depth follows the spread of frame arrival times (periodic Bluetooth hold-ups are
  absorbed instead of concealed: 1 s → 0.2 s concealed per minute on a simulated 30 ms link with 60-77 ms gaps), and
  frames lost for lateness are filled with Opus concealment (libopus decoding).
- iPhone playout: the statistics show the playout delay the listener really had (the buffer's level: 44-46 ms on
  the reference link, 0.3-1.1 % concealed) instead of the target (105-110 ms, which overstated it). The arrival
  spread is measured around the far clock's own rate (a drift of 2 % used to hold the target at its maximum, or run
  the buffer dry every few seconds), arrival times are taken when a frame comes off the link rather than when the
  audio queue gets to it, and the first 2 s of a call no longer count (a ~260 ms hold-up while the connection
  interval is shortened kept the target at its maximum for 10 s); a slow far clock is made up for in quiet frames.
- Android client: the iPhone's playout tuning ported (arrival-spread depth around a drift line, first 2 s left out,
  quiet-frame fill for a slow far clock, concealment of frames dropped for lateness, arrivals stamped off the link,
  the same call statistics); its trace tests give the same numbers as TetherCore's.
- During a bridged call the Android phone is silenced on more phones: Samsung (as before), Qualcomm (voice-call
  stream mute plus microphone mute) and MediaTek (its speech mute controls; never Android's microphone mute, which
  there also mutes the iPhone's voice); other phones get the earpiece muted. The Link tab shows "Android phone
  silent".
- Call statistics from the Android phone (frame spacing from the helper, link queue delay, uplink arrival, PHY,
  helper figures) arrive in the iPhone's Link log after each call (`audio.stats`). The call-audio self-test measures
  each uplink path's delay.
- TetherCore carries libopus 1.5.2 (`COpus` target) with `LibOpusDecoder` / `LibOpusEncoder`: Opus with packet-loss
  concealment and complexity control on the iPhone, checked against AudioToolbox's Opus both ways.
- Calls: the fast Bluetooth connection interval is requested at the first ring, and the iPhone's playout buffer
  adapts to bursty arrival (about 1 % of a call concealed instead of 4-6 %).

### Platforms

- Android 10 and later are supported (was 12): call audio is attempted on Android 11 and 12 (voice-call capture and
  the incall-music inject path) and the app says clearly when the phone cannot bridge call audio (Android 10). Version
  guards for the newer Bluetooth, telephony, notification and Telecom APIs, legacy Bluetooth permissions below 12, and
  a lint check that fails on unguarded newer APIs. Feature table: [docs/devices/android-versions.md](docs/devices/android-versions.md).
- Opt-in TCP debugging fallback for the audio helper: where Wireless debugging is missing (Android 10) or fails,
  Tether connects to the phone's adbd in `adb tcpip` mode on `127.0.0.1:5555` (port settable, key approval). Setup in
  [docs/SETUP.md](docs/SETUP.md); the security trade-off is in [SECURITY.md](SECURITY.md).
- The iPhone app runs on iOS 16 (it needed 17): Observation comes from swift-perception, a few iOS 17 views have
  iOS 16 stand-ins; iOS 17 and later behave as before. The Swift package needs network access at build time.

### Link

- Stable link while the phones are also paired for Bluetooth tethering (the Android phone holds an LE link during a
  session, so the session runs over LE / L2CAP and does not move between links).
- Reconnects after the app is closed and reopened (within ~1-3 s), after a link drop while the app is in the
  background (under 1 s), and after the Android app restarts.
- A suspended iPhone is woken after 15 minutes of silence instead of having its session dropped (it relinked,
  handshook and synced every 15 minutes); a session is ended only if the woken iPhone still does not answer.
- The Android phone kept failing to advertise after many link changes ("too many advertisers"): fixed.
- The Android phone knows the client kind "android" and holds / pulses the LE link only for an iPhone (a new
  client's kind is known at its first sync).

### Fixes

- After an update the Android phone's link service starts as soon as the app's process starts, not only when Samsung
  delivers the delayed update broadcast; until then the iPhone could not link and calls were not bridged.
- The other side could not hear the iPhone (#2, Galaxy Z Fold 6): during a bridged call the Android phone also muted
  its own microphone (through Android's mic mute, and on Samsung its tx control key), and on several audio systems
  that mute silences the injected iPhone voice too. The phone's microphone now stays on by default on every phone
  (its earpiece is still silenced); a new setting "Mute this phone's microphone during bridged calls" (Android app ›
  Call audio, and a switch in the iPhone's Link tab) turns it on with one mute per vendor, and then a check during
  the call compares the iPhone's speech with what the call's uplink carries, undoes the mute when the uplink stays
  silent, and remembers that for the phone model. The self-test runs the working inject method once more with the
  mic muted, its first row and the link log say whether the uplink injection opened, with which method and with
  which mute, and the link log flags an iPhone that sent only silence. New optional `micMute`, `uplink` and `capture`
  in `status.helper`, the `audio.set` message, and the helper's LOCAL frame (protocol §5, §6); docs/TROUBLESHOOTING.md
  "The other side cannot hear me".
- The Android phone's own microphone and earpiece now leave a bridged call instead of being muted (#2): Tether
  puts the call in Android's redirect audio mode (`MODE_CALL_REDIRECT`, Android 13+; set by the audio helper, which
  Android lets own the mode over Telecom's), in which the platform stops routing the call to the phone's mic and
  earpiece while the uplink injection and downlink capture go on. So the other side hears only the iPhone (no doubled
  voice, no bag noise, no echo of their own voice from the iPhone's speaker), without the mutes that silenced the
  injected voice on some phones. Each call checks the mode: it is set once the downlink has audio, set again when
  Telecom takes it back (3 times at most), undone when the downlink goes silent in it or when the iPhone's speech stops
  reaching the uplink, and what it found is remembered per phone model; a phone that breaks it falls back to the call
  screening mode (where the phone declares it) and then to an open microphone. The setting becomes "This phone's
  microphone during bridged calls: Off during calls (default) / Muted / On" on both phones; the self-test adds a
  `mic:<mode>` row per mode (mic level, tone and downlink without and with the mode). New optional `mic` and `micPath`
  in `status.helper`, `mic` in `audio.set` (`micMute` still read), the helper's `mic` report and `redirect` memory
  (protocol §5, §6); the helper's `mode` command; docs/TROUBLESHOOTING.md, docs/devices.
- Wireless debugging pairing from the notification no longer closes the app (#1): the work runs in a short foreground
  service instead of the notification's broadcast, a wrong or expired code is reported instead of being taken as
  success, and each failure (no Wi-Fi, pairing window closed, wrong code, connected later) says what to do, in English
  and Persian.
- Dates (also Persian calendar ones), version numbers, IP addresses and amounts in texts are no longer shown as
  phone numbers on the iPhone or the Android client, or picked by "Call with"; numbers written with dots
  (555.123.4567) now are.
- Contacts: a number's custom kind ("Satellite") is shown on the iPhone and kept when a contact is edited there; the
  Android phone now stores labels sent with `contact.add` / `contact.update`, and an empty label clears one.
- Fixed by those tests: a damaged iPhone data file is now kept aside instead of being overwritten; the Android
  client no longer deletes all local texts or calls on a malformed `sync.ids` page; a `tel:` link holding only an
  extension no longer dials the extension; the debug hooks no longer accept `+10000000000`.

### Tests and tooling

- Tests for future changes: protocol fixtures read by both implementations (old and newer app variants), an iPhone
  app test target (saved-data format, message handling, links), security and framing edge cases, the A54's safety
  guards and helper login, the Android client's synced state and call rules; about 380 automatic tests in all.
  `tools/test-all.sh` runs every check, `tools/check-private.sh` scans changes for private values,
  `tools/device-test.sh` runs the test-line checks on the phone, and CI runs on every push. See docs/TESTING.md.
- The test line behaves like a real call: nothing read its injected uplink, and an unread remote submix plays it ~10 %
  slower than real time (14.4 kHz for 16 kHz), which no network does; the helper now reads it as the far end would.
- Debug: `only none` no longer stops `loopback_call`; `loopback_call selftest`, `inject_ms`.

## 1.0.0 — first public release

- Calls on the iPhone through CallKit with two-way call audio (Opus 16 kHz) on Android phones that allow call-audio
  interception; ringback while dialling, speaker, hold, mute, keypad, call waiting, moving a call between devices.
- Messages: full sync, live texts, send from either SIM, shared read state, delete, mute, block, one-time codes,
  rich text, notifications with reply.
- Contacts with favourites and editing; Recents with search, delete and a missed-call badge.
- Link tab: battery and signal per SIM, remote switches for mobile data, data SIM, hotspot, Bluetooth tethering,
  airplane mode, network mode, and Share VPN.
- End-to-end encrypted link (P-256 handshake, AES-256-GCM) over Bluetooth LE L2CAP with a GATT fallback; no
  dependence on Bluetooth pairing, so it works alongside Bluetooth tethering.
- iPhone and iPad; English and Persian; light and dark.
- Local configuration for team id, bundle id and display name; scripts that find the connected devices.
