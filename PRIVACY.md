# Privacy

Voice Command has no server of its own and collects nothing. Data only goes where you send it:

| Data | Where it goes |
|---|---|
| Recording | only to the speech recognition you choose: the Pebble app (locally, or in the cloud to Wispr Flow, as set in the Pebble app), [Groq](https://groq.com) with your own API key, or your own pebble-stt server. pebble-stt processes audio in memory only, never stores it and does not log the text. |
| Recognized text | to Voice Command Service on the same phone, over `127.0.0.1`. Requests are signed with your key (HMAC); the key itself is never sent. |
| SMS, calls | through Android on your phone, like any SMS or call you make yourself. |
| Signal messages | to your own Signal bridge (https only), which passes them to signal-cli, a linked device of your Signal account. Number and text are not logged. |
| Notes, lists, reminders, contacts | stay in Voice Command Service on the phone. Android backup is off (`allowBackup="false"`). Reminders on the watch are stored on the watch until they ring. |
| Keys and tokens | stay in the Pebble app (watch app settings) and in Voice Command Service. They are never stored on the watch and never written to a log. |

Logs: the watch app and the Pebble app log no message text, keys or phone numbers. Only the Log tab of
Voice Command Service on your phone shows the recognized text of the last commands.
