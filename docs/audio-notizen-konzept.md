# Konzept: Offline-Audionotizen → Notizen → Erinnerungen

Status: **Konzept / Planung.** Noch nichts gebaut. Diese Notiz hält die
Machbarkeitsanalyse fest (Stand 2026-12-13).

## Idee

Eine **eigene Uhr-App** (Pebble Time 2 / emery), die Sprachmemos **auch ohne
Handyverbindung** aufnimmt und auf der Uhr zwischenspeichert. Sobald die
Bluetooth-Verbindung zum Handy wieder da ist, werden **alle gepufferten Memos
automatisch transkribiert und als Notizen abgelegt**. Aus einer Notiz lässt sich
auf dem Handy eine **Erinnerung** erzeugen.

Abgrenzung: Es geht um **Fall A** — die Verbindung *Uhr ↔ Handy (Bluetooth)*
fehlt (Handy zu weit weg / aus). Nur dann muss der Puffer auf der Uhr liegen.
(Fehlt nur das *Internet* des Handys, bräuchte es keine Uhr-Pufferung — dann
würde die Uhr wie gewohnt streamen und die Warteschlange läge auf dem Handy.)

## Warum dieses Konzept gut passt

- **Kein riskanter verzögerter Bestätigungsschritt.** Audio → Notiz ist
  harmlos; es wird nichts an jemanden gesendet. Erinnerungen entstehen auf dem
  Handy, wo der transkribierte Text in Ruhe geprüft wird. Damit entfällt das
  größte Problem der früheren „Sprachbefehle offline"-Idee (eine Bestätigung
  „an X senden: …", die erst Minuten später erscheint).
- **Die Handy-Hälfte existiert größtenteils schon** im bestehenden
  `voice-command`-Ökosystem und kann wiederverwendet werden:
  - STT: `stt-server/server/pebble_stt.py` (Parakeet/Whisper)
  - Notizen: `android/src/de/uaparit/voicecommand/Notes.java`, `NoteBook.java`, `NotesTab.java`
  - Erinnerungen inkl. Parser/Planung: `ReminderParser.java`, `Reminders.java`,
    `ReminderService.java`, `ReminderReceiver.java`, `RemindersTab.java`
  - Reminder-Pfad zur Uhr: `watch-app/src/c/reminder.c` / `src/pkjs/reminder.js`
- **Gutmütige Qualität:** Notizen vertragen kleine Transkriptionsfehler viel
  besser als die Namenserkennung bei Anrufen/Nachrichten. Darum ist starke
  Audiokompression hier unkritisch.

## Pipeline

```
Uhr (offline):  Vordergrund-App, mic_capture_start() → 8 kHz + ADPCM
                → data_logging (Flash, überlebt App-Schließen/Neustart)
                → jede Memo mit Kopf: {id, Zeitstempel, Codec, Rate}
     │  (Bluetooth wieder da)
     ▼
Handy:          empfängt die Memos → dekodiert → STT-Server → Text
                → neue Notiz (Zeitstempel = Aufnahmezeit, nicht Transkriptionszeit)
                → optional: aus Notiz eine Erinnerung erzeugen (Parser vorhanden)
                → Erinnerung benachrichtigt die Uhr (Pfad existiert)
```

Die Uhr ist ein „dummer" Rekorder + Puffer; alle Intelligenz bleibt auf dem Handy.

## Machbarkeit Stück für Stück

- **Offline-Aufnahme:** `mic_capture_start()` liefert lokales 16-kHz-mono-PCM
  (320 Samples / 20 ms je Callback). Mikrofon-Freigabe „persists offline until
  updated by the phone" — einmal online erteilt, wirkt sie offline. **Nur
  Vordergrund** (kein Watchface, kein Hintergrund): App öffnen, tippen, sprechen.
- **Überleben ohne Verbindung:** `data_logging_*` ist genau das
  Store-and-forward-Subsystem (schreibt auf Flash, schickt automatisch beim
  Reconnect zum Handy). Überlebt App-Schließen und Neustart. Wichtig: Die App
  kann ihre eigenen DataLogging-Daten **nicht zurücklesen** — der einzige Weg
  zurück zum Handy ist die automatische Zustellung von DataLogging.
- **Automatisch alle Audios → Notizen:** Der Handy-Dienst transkribiert jede
  eingegangene Memo und legt eine Notiz an (Erweiterung von `Notes`). Braucht in
  dem Moment Internet; fehlt es, wartet die Queue **auf dem Handy** (echter
  Speicher, trivial).
- **Notiz → Erinnerung:** größtenteils vorhandene Logik; evtl. nur ein
  „Erinnerung aus dieser Notiz"-Knopf im Notes-/Reminders-Tab.

## Audioformat / Kapazität

Mikrofon fest: 16 kHz mono, 16-bit. Verkleinern per reiner Integer-Mathematik
(kein Codec, kein float) **vor** dem Schreiben in DataLogging:

- **Downsampling** 16 → 8 kHz (Telefonqualität, für STT ok). Nicht unter 8 kHz
  (Zischlaute/Erkennung leiden).
- **Bittiefe** per µ-law (8-bit, logarithmisch) oder **ADPCM** (4-bit, 4:1).
- Optional **Stille-Unterdrückung (VAD)** per Energie-Schwelle (spart ~20–40 %).

Deckel: DataLogging stellt **~640 KB systemweit geteilt** bereit („subject to
change" — am Gerät messen). Daraus ergibt sich die Gesamtdauer aller offenen Memos:

| Format | Rate | ~Dauer gesamt (bei ~600 KB) |
|---|---|---|
| Roh 16 kHz / 16-bit | 32 KB/s | ~19 s |
| 8 kHz / 16-bit | 16 KB/s | ~38 s |
| 8 kHz / 8-bit µ-law | 8 KB/s | ~1,2 min |
| **8 kHz / ADPCM 4-bit** | **4 KB/s** | **~2,5 min (empfohlen)** |
| 8 kHz / ADPCM + VAD | ~2,8 KB/s | ~3,5 min |

Empfehlung: **8 kHz + ADPCM 4-bit** als Ziel; **8 kHz + µ-law** als einfacherer
erster Wurf (viel weniger Code).

## Harte Grenzen / offene Risiken

1. **Zustellung ist der kritische Pfad — zuerst am Gerät verifizieren.**
   DataLogging liefert nur an einen **nativen PebbleKit-Android-Empfänger**
   (`PebbleDataLogReceiver`), **nicht** an PKJS. Der Android-Dienst müsste sich
   zusätzlich als solcher für die neue App-UUID registrieren, und ob die
   aktuelle rePebble-Handy-App DataLogging an Dritt-Empfänger weiterreicht, ist
   unklar. **Vor jedem Bau auf echter Uhr+Handy testen** — daran hängt das
   gesamte „überlebt den Neustart".
2. **Kapazität fest gedeckelt** (~2,5 min bei 8 kHz ADPCM). „Voll" sauber
   behandeln: **neue Aufnahme ablehnen** statt die älteste Memo stillschweigend
   zu überschreiben (DataLogging überschreibt sonst von allein die eigenen
   ältesten Daten).
3. **Dekoder auf dem Handy** (ADPCM/µ-law → 16 kHz PCM vor dem STT). Klein, aber
   neuer Code + fester Format-Vertrag Uhr↔Handy.
4. **Idempotenz:** Memos per eindeutiger `id`, damit beim Reconnect nichts
   doppelt transkribiert wird.
5. **Nur Vordergrund** + Mic-Freigabe muss vorher (online) synchronisiert sein.

## Offene Design-Entscheidungen

- **Eigene Android-App** vs. **bestehenden `voice-command`-Dienst erweitern**
  (zweiter Empfänger). Wiederverwenden spart viel (STT, Notizen, Erinnerungen,
  Kontakte vorhanden), koppelt aber zwei Produkte. Tendenz: als **Modul im
  bestehenden Dienst**, dazu eigene Uhr-App mit eigener UUID.
- **Memo-Grenzen:** ein DataLogging-Session mit In-Band-Framing (Kopf-/
  Ende-Marker). Nicht ein Tag pro Memo (Tags/Platz begrenzt).
- **Erinnerung automatisch** (Parser rät Zeit aus dem Text) vs. nur manuell pro
  Notiz.

## Empfohlener erster Schritt

Noch kein Code. Zuerst auf echter Uhr + echtem Handy prüfen, ob **DataLogging
überhaupt bei einem eigenen PebbleKit-Android-Empfänger ankommt** (Punkt 1). Erst
wenn das trägt, lohnt sich der Rest.
