# Voice Command (watch app)

Pebble watch app for the Pebble Time 2 (`emery`) and Pebble Round 2 (`gabbro`). Overview, commands and setup
are in the [main README](../README.md).

## Build and test

Needs Pebble SDK 4.44 and pebble-tool 5.1.2 or newer. Apps using the microphone run on firmware 4.44.3 or newer.

```bash
pebble build                       # build/watch-app.pbw and build/voice-command-<version>.pbw
pebble install --emulator emery    # or gabbro
node tests/pkjs_test.js            # PKJS tests: HMAC, Groq request, settings page, reminders
```

## Emulator helpers

- `tests/emulator/fake_stt.py <port> say.txt` answers every recording with the text in `say.txt`, as a stand-in
  for your own speech server.
- `tests/emulator/fake_config.py save url=http://127.0.0.1:<port> token=<token> service=true servicePort=1821`
  saves settings as if the settings page had been used on the phone. Run it with the Python of your pebble-tool
  installation. `EMU=gabbro` selects the round emulator.
- `../android/test/.../DevServer.java` runs the Android service logic on the PC (see `android/test.sh` for the
  class list): `java ... de.uaparit.voicecommand.DevServer <port> <key>`.

## Layout

| File | Purpose |
|---|---|
| `src/c/main.c` | entry point, dispatches buttons and touch |
| `src/c/voice.c` | recording (microphone stream or dictation), waiting, preview, call, find phone |
| `src/c/view.c` | display: title, text, scrolling preview, footer with button hints, round layout |
| `src/c/reminder.c` | reminders on the watch: wakeups, ringing, stop |
| `src/c/comm.c` | AppMessage with PKJS |
| `src/c/sent.c`, `sound.c`, `doubletap.c`, `lang.c` | send animation, tones, touch, English/German |
| `src/pkjs/index.js` | speech recognition, signed requests to the service, settings, reminder sync |
| `src/pkjs/config_page.js` | settings page (data: URI) |
| `src/pkjs/groq.js`, `hmac.js`, `reminder.js`, `version.js` | helpers |
| `assets/` | SVG sources of the icons |
