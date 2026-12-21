# Voice Command

Voice commands for the Pebble Time 2 and Pebble Round 2: press Select (or double tap the screen), speak, press Select again.
Your phone then calls someone, sends an SMS or a Signal message, saves a note or a reminder, or rings so you
can find it. Messages are only sent after you confirm a preview on the watch.

English and German commands are always understood. The watch app and the Android app follow the phone
language (English by default) and can be switched in the settings.

## Screenshots

Pebble Time 2: start, recording, SMS preview, sent, reminder, call, find phone, note.

<p>
<img src="docs/screenshots/emery_1.png" width="150" alt="Start screen">
<img src="docs/screenshots/emery_2.png" width="150" alt="Recording">
<img src="docs/screenshots/emery_3.png" width="150" alt="SMS preview">
<img src="docs/screenshots/emery_4.png" width="150" alt="SMS sent">
</p>
<p>
<img src="docs/screenshots/emery_5.png" width="150" alt="Reminder ringing">
<img src="docs/screenshots/emery_6.png" width="150" alt="Calling">
<img src="docs/screenshots/emery_7.png" width="150" alt="Find phone">
<img src="docs/screenshots/emery_8.png" width="150" alt="Note preview">
</p>

Pebble Round 2:

<p>
<img src="docs/screenshots/gabbro_1.png" width="150" alt="Start screen, round">
<img src="docs/screenshots/gabbro_3.png" width="150" alt="SMS preview, round">
<img src="docs/screenshots/gabbro_5.png" width="150" alt="Reminder, round">
<img src="docs/screenshots/gabbro_8.png" width="150" alt="Note preview, round">
</p>

Watch app settings in the Pebble app (tabs Service and Settings):

<p>
<img src="docs/screenshots/settings_service.png" width="260" alt="Settings: Service tab">
<img src="docs/screenshots/settings_settings.png" width="260" alt="Settings: Settings tab">
</p>

Android app Voice Command Service (Notes, Reminders, Service):

<p>
<img src="docs/screenshots/app_notes.png" width="260" alt="Service app: notes">
<img src="docs/screenshots/app_reminder.png" width="260" alt="Service app: reminders">
<img src="docs/screenshots/app_service.png" width="260" alt="Service app: service tab">
</p>

## How it works

```
Watch (Voice Command)  --mic-->  Pebble app (PKJS)  --audio-->  speech recognition
                                        |                       (Pebble dictation, Groq or your own server)
                                        |  text
                                        v
                       Voice Command Service (Android, 127.0.0.1)  -->  call, SMS, note, reminder, ring
                                        |
                                        +-->  Signal bridge on your server (optional)  -->  Signal message
```

| Part | Folder | Needed |
|---|---|---|
| Watch app **Voice Command** | [`watch-app/`](watch-app) | yes |
| Android app **Voice Command Service** | [`android/`](android) | to carry out commands; without it the watch only shows the text |
| Speech server **pebble-stt** | [`stt-server/`](stt-server) | only if you choose "Own server" for speech recognition |
| **Signal bridge** | [`signal-bridge/`](signal-bridge) | only for Signal messages |

Ready-made `.pbw` and `.apk` files are attached to the [releases](../../releases). The watch app is also in the
Pebble app store.

## Requirements

- Pebble Time 2 (emery) or Pebble Round 2 (gabbro) with firmware 4.44.3 or newer (microphone API)
- Android phone with the Pebble app; the service needs Android 12 (API 31) or newer
- Microphone permission for Voice Command in the Pebble app

## Commands

| Command | Examples | Confirmation |
|---|---|---|
| Call | "Call Mom", "Call Mom please", "Rufe Mama an" | yes (setting "Confirm calls" in the watch app, on by default); when off, only if the name roughly matches |
| SMS | "Text Lisa I'm running late", "Send a message to Lisa saying I'll be late", "Tell Lisa that I'm on my way", "SMS an Lisa: Bin gleich da" | yes |
| Signal | "Signal to Lisa: on my way", "Send Lisa a Signal message saying …", "Message Lisa on Signal: …" | yes |
| Note | "Take a note: call the dentist", "New note: buy milk", "Jot down parking level 3", "Note into my shopping list: milk" | yes |
| New list | "New list: holiday", "Create a list called camping" | yes |
| Reminder | "Remind me at 6 pm to get the laundry", "Remind me in 20 minutes to check the cake", "Remind me tomorrow morning to call Lisa", "Remind me on Friday at 6 pm to go to the gym", "Don't let me forget the keys tonight" | yes |
| Find phone | "Find my phone", "Where's my phone?", "Ring my phone", "I can't find my phone" | no |
| Flashlight | "Flashlight on", "Flashlight off", "Turn on the flashlight", "Taschenlampe an" | no |

- **Contacts** come from the service's own contact list. Say a name the way it is written there, e.g. "Mom" or "Mama".
- **Reminders without a time** get a default time: morning 8:00, noon 12:00, afternoon 15:00, evening 19:00, a day alone 9:00. Weekdays ("on Friday") and dates ("on May 12th") work; repeating reminders and "next week" do not yet.
- **Reminders** ring on the watch (default, up to 8, one per minute) or on the phone like an alarm clock.
- **WhatsApp, Telegram and other messengers** are rejected, nothing is sent.

The full list with all phrasings and error messages is in the service app under menu ⋮ → Help.

## On the watch

- **Select or double tap:** start and stop recording, send a preview.
- **Back while recording:** discards it, the phone does not process it.
- **Preview:** Select sends, Back discards; Up/Down scroll a long text; a footer names the buttons (setting "Button hints"). A preview expires after 60 s.
- **Call view:** Select hangs up, Back returns to the start screen without hanging up (the call keeps running on the phone). **Find phone:** Back stops the ringing.
- **Reminder ringing:** takes priority over everything else; Back stops it, Up/Down scroll the text.
- **Sounds:** 1 short ready, 2 short recognized, 3 short sent, 1 long error. Silent during quiet time and can be turned off. The Round 2 has no speaker; it only vibrates.

## Speech recognition

Choose it in the watch app settings (gear icon in the Pebble app):

| Option | What happens | You need |
|---|---|---|
| Pebble dictation (default) | Recognition by the Pebble app, local or in the cloud (Wispr Flow) as set there | nothing |
| Groq | The recording goes to `api.groq.com` | a Groq API key |
| Own server | The recording goes to your [pebble-stt](stt-server) server | address and token |

Keys and tokens stay in the Pebble app on your phone. They are never stored on the watch. Uninstalling the watch
app does not delete them; use **Delete all settings** in the Reset tab of the settings page.

## Setup

1. **Watch app:**
   - Install Voice Command from the Pebble app store or sideload `voice-command-<version>.pbw`.
   - Allow the microphone for Voice Command in the Pebble app.
2. **Android app:**
   - Install `VoiceCommandService-<version>.apk` and open it.
   - A setup guide walks you through permissions, key, contacts and a test command (details: [android/README.md](android/README.md)).
3. **Watch app settings:**
   - Choose the speech recognition.
   - Turn on "Send to Voice Command Service".
   - Enter port and key from the service app (menu ⋮ → Service → Connection to the watch).
4. **Test:**
   - Turn on test mode in the service and say "Call Mom".
   - The watch shows "(Test) Mom", nothing is dialed.

## Privacy

See [PRIVACY.md](PRIVACY.md).

## Building

Watch app (Pebble SDK 4.44, pebble-tool 5.1.2 or newer):

```bash
cd watch-app
pebble build                       # build/watch-app.pbw and build/voice-command-<version>.pbw
pebble install --emulator emery    # or gabbro
node tests/pkjs_test.js            # PKJS tests
```

Android app (JDK 17, Android SDK platform 35 and build-tools 35.0.1, no Gradle):

```bash
cd android
./test.sh                                  # command parser, reminders, HTTP server
ANDROID_HOME=~/android-sdk ./build.sh      # build/VoiceCommandService-<version>.apk
```

`build.sh` creates a signing key in `android/keystore/` on the first run. Keep it safe: Android only accepts
updates signed with the same key.

Servers (Python 3):

```bash
python3 signal-bridge/tests/test_bridge.py
```

Installation guides: [stt-server/INSTALL.md](stt-server/INSTALL.md) and [signal-bridge/INSTALL.md](signal-bridge/INSTALL.md).

## Project layout

```
watch-app/        Pebble watch app
  src/c/          C: main.c entry point, voice.c recording and states, view.c display, comm.c AppMessage,
                  reminder.c reminders, sent.c animations, sound.c tones, doubletap.c touch, lang.c English/German
  src/pkjs/       phone side in the Pebble app: index.js, groq.js, config_page.js (settings page)
  tests/          PKJS tests, emulator helpers (fake speech server, fake settings page)
android/          Voice Command Service: CommandHandler (commands), ReminderParser (times),
                  CommandProcessor (confirmation), LocalHttpServer + RequestAuth (127.0.0.1, HMAC)
stt-server/       speech recognition server (Parakeet, Whisper)
signal-bridge/    small HTTP bridge to signal-cli
```

## License

[0BSD](LICENSE): use it however you like. Third-party software is listed in [THIRD_PARTY.md](THIRD_PARTY.md).

Vibecoded with Claude.
