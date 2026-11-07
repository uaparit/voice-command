# Voice Command Service (Android)

The Android app that carries out the commands of the watch app **Voice Command**. It receives the recognized
text from the Pebble app on the same phone, understands the command and calls, sends an SMS or Signal message,
saves a note or reminder, or makes the phone ring. Answers appear on the watch in green, or in orange when
nothing was done.

- Listens only on `127.0.0.1`, so it cannot be reached from Wi-Fi.
- Accepts requests only with your key. The key itself never travels over the connection: requests are signed with HMAC.
- SMS, Signal, notes, lists and reminders are only carried out after you confirm the preview on the watch.
- The interface follows the phone language (German or English, per app language from Android 13). Answers to
  the watch follow the language of the watch app.

## 1. Install

Install `VoiceCommandService-<version>.apk` (Android 12 or newer). On a secondary user profile, first allow
calls and SMS for that profile in the owner profile: Settings → System → Multiple users → profile → **Turn on
phone calls and SMS**.

On the first start a **setup guide** walks you through steps 2 to 6: permissions, starting the service in test
mode, connecting the watch app, contacts and a test command it checks itself. Start it again with **Start setup again** at
the bottom of menu ⋮ → Service. The sections below describe the same steps by hand.

## 2. Permissions

The guide (or the box **Permissions** in menu ⋮ → Service) asks for:

| Permission | Why |
|---|---|
| Phone (start calls) | "Call …" |
| Phone (end calls) | hang up from the watch |
| SMS | "Text …" |
| Notifications | the service notification and "Found your phone?" |
| Contacts (optional) | only for "Import several from phone book" |

Then tap every red line (✗):

- **Battery optimization off:** otherwise the service sleeps while the phone is locked.
- **Alarms:** reminders fire on time.

On GrapheneOS the **Network** permission must be on as well. Without it the service cannot even listen on 127.0.0.1.

## 3. Settings (menu ⋮ → Service)

| Box | Field | Value |
|---|---|---|
| Status | Service active | on |
| Status | Test mode | **leave on at first**: commands are understood but nothing is carried out (orange bar at the top) |
| Connection to the watch | Port | `1821`; change it only if another app uses it (1024 to 32767, the field shows whether it is free) |
| Connection to the watch | Key | created automatically; **Copy key** |

Tap **Save** (shown at the bottom, above **Start setup again**, once something changed). The Status box then shows "Running on 127.0.0.1:1821".
**Self-test** must show "✓ Service reachable".

## 4. Contacts (tab Contacts)

The service uses its own list, independent of the phone book and Signal. The name is what you say ("Mom",
not "Jane Smith"). If a name has several words, all of them must be in the sentence. Changes apply at once.

| Button | What it does |
|---|---|
| New contact | type name and number |
| Pick from phone book | takes over **one** contact, no permission needed; edit the name before saving |
| Import several from phone book | check the numbers you want; asks once for the Contacts permission. Existing names are skipped |
| Tap an entry | edit or delete |

Imported names are full phone book names ("Lisa Smith"); shorten them to what you say. If a name only roughly
matches ("Marks" for Mark), a call is not started directly: the watch asks first.

## 5. Watch app settings

In the Pebble app open the gear icon of **Voice Command**:

- **Send to Voice Command Service:** on
- **Port:** the same as in the service, `1821` unless you changed it
- **Key:** paste the key from step 3

## 6. Test

1. With test mode on, say "Call Mom" on the watch. The watch shows "Calling" with **"(Test) Mom"**. The tab
   **Log** (menu ⋮) shows a ✓. Nobody is called.
2. Turn test mode off and save. Try again with the phone unlocked, then locked.

After a reboot the service starts by itself if "Service active" is on.

## Signal (optional)

Signal messages need the **Signal bridge** on your own server (see [signal-bridge/INSTALL.md](../signal-bridge/INSTALL.md)). In
menu ⋮ → Service → box **Signal** enter:

- the bridge address (https only; http is refused because token and message would be readable)
- the **BRIDGE_TOKEN** of the bridge, not the token of the speech server
- your country code

Then use **Send test message**. Without Signal everything else keeps working; Signal commands then answer
"Signal: not set up".

## Notes, lists and reminders

- **Notes** are saved in the tab **Notes**, in the list "Notes" unless you name another list. There you can:
  - check off, edit, delete and share entries
  - rename and delete lists
  - remove checked entries
- **Reminders** ring like an alarm clock at the given time, also in silent mode, for at most 60 s. In the
  watch app you can choose the normal ringtone instead (ring volume, quiet in silent mode). The
  notification offers **Stop** and **In 10 minutes**.
- **Reminders on the watch** (default; watch app → Settings → Reminders → Reminders on): the phone stays
  completely silent and the watch rings: 3 short pulses and/or beeps (switchable, Pebble Round 2 always
  vibrates), 3 s pause, for at most 60 s, also in quiet time. Back stops it, Up/Down scroll a long text. The watch app sets a wakeup for
  each reminder whenever it talks to the service. Pebble allows at most 8 and one per minute, so the service
  then refuses a 9th reminder or one in the same minute, and the settings page refuses to switch to the watch
  while more than 8 are planned. The tab **Reminders** lists and deletes them.
- **Find my phone** plays the alarm sound at full alarm volume plus vibration for at most 60 s. Stop it with
  Back on the watch or from the notification.

## Messages on the watch

| Message | Cause |
|---|---|
| Voice Command Service not reachable. | Service not running, different port, or the network permission of the service or the Pebble app is off. |
| Wrong key or foreign service. | Key differs between watch app and service, or another app uses the port. Nothing was sent. |
| Wrong answer from the service. | Another app answers on the port: change the port in both apps. |
| Unknown contact | Name not in the Contacts tab or understood differently (the watch shows what it understood). For SMS and Signal the name must come right after "to", "text", "message" … or right before the command word. |
| Unknown command | No command recognized. Calls and "Find my phone" run without confirmation and only accept short, clear sentences. |
| WhatsApp is not supported, only SMS and Signal | Another messenger was named. Nothing was sent. |
| No text for … | SMS or Signal without a message. |
| Text too long, please shorten | More than the watch can show before sending (about 1000 characters). |
| No time recognized | Reminder without a time, day or time of day. |
| No repeating reminders | "every Monday", "on Mondays": each reminder rings only once. |
| Say a weekday instead | "next week" and "weekend" are not supported yet; say e.g. "on Saturday". |
| No such date | For example "on February 31st". |
| No text for the reminder | Only the time was said. |
| Time is in the past | "today at …" with a time that has passed. |
| Unknown list | "Note in …:" with a list that does not exist. Say "New list: …" first. |
| List already exists | "New list: …" with a name that (almost) exists. |
| Reminder not allowed | The Alarms permission is missing. |
| Text too long (max. 140) | Reminders may have at most 140 characters. |
| Maximum reached (8) | Reminders are on the watch and 8 are already planned; delete one first. |
| Time already taken | Reminders are on the watch, which allows only one per minute. |
| Call failed / SMS failed | Permission missing, or calls and SMS are not allowed in this profile. |
| No network, not sent | No network or airplane mode; the SMS was not sent. |
| SMS maybe sent | The network did not answer in time; the SMS may have been sent anyway. |
| Hanging up not allowed | The "End calls" permission is missing. |
| Signal: not set up / wrong token / bridge not reachable / invalid number | See the Signal section; check address, token and country code. |
| Signal: maybe sent | The bridge did not answer in time; the message may have been sent anyway. |
| Signal: (other text) | Message from signal-cli, e.g. the recipient is not on Signal. |
| Expired, please speak again | More than 60 s until confirmation, or the service restarted in between. |
| No answer from the service. | The service hangs: save under menu ⋮ → Service (restarts it). |

## Building

```bash
./test.sh                                  # command parser, confirmation, HTTP server on the PC
ANDROID_HOME=~/android-sdk ./build.sh      # build/VoiceCommandService-<version>.apk
```

Needs JDK 17 and the Android SDK (`platforms;android-35`, `build-tools;35.0.1`), no Gradle. The signing key is
created in `keystore/` on the first build and is not part of the repository. **Back it up:** Android
only installs updates signed with the same key.

The source of the app icon is `service_icon.svg`. Overview of the whole project: [main README](../README.md).
