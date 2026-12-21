# Konzept: Zweistufiger Spracheingabe-Modus

Status: **Konzept / Planung.** Noch nichts gebaut. (Stand 2026-12-17.)

## Idee

Ein **optionaler** Modus (Standard aus), in dem ein Befehl in zwei getrennten
Aufnahmen entsteht:

1. **Schritt 1 — Ziel:** nur „was/an wen" einsprechen, z. B. `signal ingo`,
   `sms ingo`, `neue Notiz`, `Erinnerung morgen 9 Uhr`. Das Ergebnis wird **groß**
   angezeigt und bestätigt.
2. **Schritt 2 — Inhalt:** die eigentliche Nachricht einsprechen. Danach die
   gewohnte Vorschau (Empfänger + Text) und erneut bestätigen.

**Zweck:** Der Empfängername (bzw. bei Erinnerungen die Zeit) wird kurz und
getrennt geprüft, bevor die lange Nachricht gesprochen wird. Heute scheitert eine
lange Nachricht komplett, wenn der Name am Anfang falsch erkannt wurde.

## Entscheidungen (mit der Nutzerin abgestimmt)

- **Gilt für alle vier Arten** (SMS, Signal, Notiz, Erinnerung). Der große Gewinn
  (Namensprüfung) betrifft SMS/Signal; bei Notiz/Erinnerung trennt es Absicht und
  Inhalt, was die Erkennung ebenfalls verbessert.
- **Erinnerung: Zeit/Datum in Schritt 1**, z. B. `Erinnerung morgen 9 Uhr`; der
  Erinnerungstext kommt in Schritt 2.
- **Anrufe sind ausgenommen.** Ein Anruf hat keinen Inhalt; `anrufe ingo` läuft
  wie heute (Ziel bestätigen → anrufen), ohne zweite Aufnahme.
- **Beide Schritte sind wiederholbar** (Fehlerkennung → neu einsprechen), siehe
  Tastenbelegung.
- **Alter Service:** `MIN_SERVICE_VERSION` anheben; kennt der Service die neuen
  Endpoints nicht (404), fällt PKJS für diesen Befehl auf einstufig zurück und
  zeigt den vorhandenen „Service veraltet"-Hinweis.

## Tastenbelegung (Uhr)

`Up`/`Down` bleiben zum **Scrollen** langer Vorschauen (`main.c:59`),
`Select`/Doppeltipp = übernehmen.

**Ziel-Bestätigung (groß):**
- `SELECT` / Doppeltipp = richtig → Inhalt aufnehmen
- `BACK` (kurz) = Ziel nochmal einsprechen
- `BACK` (lang) = App verlassen (abbrechen) — Firmware-Verhalten, ohnehin so

**End-Vorschau (Empfänger + Text):**
- `UP`/`DOWN` = scrollen
- `SELECT` / Doppeltipp = senden
- `BACK` (kurz) = Inhalt nochmal einsprechen (Ziel bleibt)
- `BACK` (lang) = App verlassen (abbrechen)

> Folge: Fällt dir erst in der End-Vorschau auf, dass das **Ziel** falsch war,
> verlässt du mit langem Back und beginnst neu. Ein „Ziel aus Schritt 2 heraus
> korrigieren" gibt es bewusst nicht (hielte die Logik einfach). Im einstufigen
> Modus bleibt `Back` = abbrechen wie bisher; die neue Bedeutung gilt nur in den
> Zweistufen-Ansichten.

## Ablauf

```
Schritt 1:  Uhr nimmt "signal ingo" auf → STT (PKJS)
            → POST /command/target  (neuer Endpoint, signiert)
              Service parst Kind + Empfänger, legt Ziel-Pending an (ohne Inhalt),
              gibt targetId + "Signal an Ingo" zurück
            → Uhr zeigt das GROSS
   SELECT → weiter        BACK → Ziel nochmal (neuer /command/target)

Schritt 2:  Uhr nimmt den Inhalt auf → STT (PKJS)
            → POST /command/body  (targetId + Inhalt)
              Service setzt den Inhalt ein, erzeugt die normale Vorschau-Pending,
              gibt die gewohnte 202-Vorschau (id, kind, head, text) zurück
            → Uhr zeigt Empfänger + Text
   SELECT → /command/confirm → ausgeführt      BACK → Inhalt nochmal (/command/body, Ziel bleibt)
```

Zwei Bestätigungen; die **finale Vorschau mit Empfänger + vollem Text bleibt
erhalten**, bevor etwas rausgeht (Sicherheit).

## Umsetzung je Komponente

### Service (Android, `CommandProcessor` / `CommandHandler`)
- **Günstig, weil viel vorhanden:** `CommandHandler.parse("signal ingo")` liefert
  heute schon `NO_MESSAGE` **mit aufgelöstem `name` + `number`**
  (`CommandHandler.java:158`). Die Pending/Confirm-Mechanik mit Zufalls-ID und
  60-s-Ablauf ist ebenfalls da (`CommandProcessor.java:76,230,246`).
- **Neu:** zwei Pfade in `handle(...)`:
  - `/command/target`: Text parsen, ein **Ziel-Pending** (Kind + name/number bzw.
    Listenname bzw. Erinnerungszeit, Inhalt noch leer) mit `targetId` ablegen,
    `202 targetId\nkind\nhead` zurück.
    - Akzeptiert: `NO_MESSAGE` (SMS/Signal), `NOTE`/`NO_NOTE_TEXT` (Notiz, Liste),
      Erinnerung **mit Zeit, aber leerem Text** (dafür `ReminderParser` tolerant
      machen: Zeit behalten, leerer Text ok; große Anzeige via
      `ReminderParser.describe`, vgl. `CommandProcessor.java:205`).
    - Anruf (`CALL`/`CALL_ASK`): kein Ziel-Pending, sondern direkt die normale
      Anruf-Bestätigung zurückgeben → Uhr behandelt sie als End-Bestätigung
      (kein Inhalt-Schritt).
    - Nichts auflösbar (`NO_CONTACT`/`UNKNOWN`): 422 → Uhr zeigt Fehler, Nutzerin
      wiederholt Schritt 1 (Back).
  - `/command/body`: `targetId` + Inhalt; Ziel-Pending holen (abgelaufen → Fehler),
    Inhalt einsetzen, Längen/`watchReminderError` prüfen, normale Vorschau-Pending
    erzeugen und die gewohnte `202`-Vorschau zurückgeben.
- `/command/confirm` unverändert.
- `LocalHttpServer` reicht Pfade ohnehin an `handle(...)` → minimal.
- Tests in `LogicTest` (Android-frei). Versions-Bump.

### PKJS (`index.js`)
- Phasen-Routing: die **erste** Aufnahme eines Befehls geht an `/command/target`,
  die **zweite** an `/command/body` (mit gemerkter `targetId`).
- Die Uhr signalisiert die Phase, da PKJS den Select auf der Uhr nicht sieht:
  kleine Steuer-Nachrichten Uhr→PKJS (z. B. `RecMode: target|body`, gesetzt bevor
  die Aufnahme/der Diktat-Text kommt). `targetId` hält PKJS aus der
  Target-Antwort. Funktioniert für Server-/Groq-/Pebble-Diktat gleich, weil die
  Zweistufigkeit über der Texterkennung liegt.
- Versions-Gate: `/command/target` == 404 → einstufig für diesen Befehl + Hinweis.

### Uhr (`voice.c` / `view.c` / `comm.c`)
- Neues Einstell-Flag `two_step` (persist, aus Settings).
- Neue Zustände: Ziel-Aufnahme → Ziel-Erkennung → **Ziel-Bestätigung (großer
  View)** → Inhalt-Aufnahme → Erkennung → bestehende End-Vorschau → senden.
- `targetId` + großer „Head" halten; `Back` = „nochmal" in den beiden
  Bestätigungs-Views (siehe Tasten), langes `Back` verlässt die App ohnehin.
- Neue AppMessage-Keys (`package.json`) für Phase/`targetId`/großen Ziel-Text.
- Neuer großer Anzeige-View in `view.c`.

### Einstellungen (`config_page.js`)
- Schalter „Zweistufig" (Standard aus), via `sendWatchSettings` an die Uhr
  (wie `Tones`/`Dictation`).

## Sicherheit (gemäß `sprachbefehl-sicherheit`)
- Neue Endpoints laufen über dieselbe Hello/HMAC-Signatur (`postToService`
  signiert Pfad + Body für jeden Suffix).
- `targetId` zufällig (`SecureRandom`), 60-s-Ablauf wie die bestehenden Pendings.
- **Kein Auto-Senden:** die finale Bestätigung bleibt; die Uhr zeigt vor dem
  Senden genau Empfänger + vollen Text.
- Testmodus führt weiterhin nichts aus (Ausführung nur in `confirm`).

## Umsetzungsstand

- **Serviceseitig fertig (2026-12-17):** `ReminderParser.parseTarget` (leerer Text
  erlaubt), `CommandHandler.parseTarget` (Kind + Empfänger ohne Inhalt), im
  `CommandProcessor` die Endpoints `/command/target` + `/command/body` mit eigener
  `targets`-Map (60-s-Ablauf, Inhalt wiederholbar, Anruf/Liste/Fehler wie einstufig).
  Antwortformate: Ziel `id\nart\nkopf` (3 Zeilen), Inhalt wie die normale Vorschau
  `id\nart\nkopf\ntext`. Tests in `LogicTest` grün, APK baut. **Version noch nicht
  angehoben** (erst wenn PKJS + Uhr fertig sind); Endpoints bis dahin ungenutzt.
- **PKJS fertig (2026-12-17):** Uhr signalt die Stufe per Key `Stage` (1 Ziel, 2 Inhalt),
  `handleText` routet zu `targetToService` (`/command/target`) bzw. `bodyToService`
  (`/command/body`, hält `pendingTargetId`); 3-Zeilen-Antwort → `{TargetId,Kind,Head}`
  (Ziel groß), 4-Zeilen → normale Vorschau (`sendPreview`). Alter Service (404) → klare
  Meldung „neueren Service nötig". Einstellung „Zweistufig" (`twoStep`) in `config_page.js`
  im Befehle-Bereich, via `sendWatchSettings` als Key `TwoStep` an die Uhr. Neue
  MessageKeys: `TwoStep`, `Stage`, `TargetId`. `pkjs_test.js` grün. (Dabei `APP_VERSION`
  in index.js auf die schon in package.json stehende 1.0.1 angeglichen — vorbestehende
  Inkonsistenz, die der Test schon rot anzeigte.)
- **Uhr fertig (2026-12-17):** `voice.c` mit Aufnahme-Phase (0/1/2) und Zustand
  `VoiceTargetConfirm`; `prv_record(phase)` sendet die Stufe (`comm_send_stage`) und nimmt auf.
  Ziel-Antwort → `voice_on_target` → großer View `SbViewTarget` (Art als Titel + Kurz-Inhalt groß;
  siehe Farb-/Titel-Vereinheitlichung unten).
  Select = Inhalt aufnehmen; Back = nochmal (Ziel bzw. Inhalt, je Phase); langes Back = App
  verlassen (Firmware). Einstellung `two_step` (Persist-Key 9) aus dem PKJS-Key `TwoStep`;
  Ziel-Nachricht per Key `TargetId` empfangen. Tasten-Hinweis „Back: nochmal" in Ziel- und
  (zweistufiger) Inhalts-Bestätigung. Baut sauber für emery + gabbro.
- **Vereinheitlichung Farben/Titel (2026-12-17):** Ansichten-Katalog als Mock
  (`docs/catalog.py` → `docs/view_catalog.png`, layouttreu zu `view.c`, 24 Ansichten).
  Die README-Screenshots entstehen genauso per PIL-Rendering
  (`docs/make_screenshots.py` → `docs/screenshots/emery_*.png`/`gabbro_*.png`, 2×,
  gabbro rund) — kein laufender Emulator nötig. Neues Farbschema in `view.c`:
  - **Reservierte Bedeutungen:** Rot = Fehler (`SbViewError`, fehlgeschlagenes
    Ergebnis/Senden, Fehler-Fußzeile), Orange = Hinweis (`SbViewNotice`),
    Grün = Erfolg (verstanden/gesendet, Anruf klingelt, Handy suchen).
  - **Pro Nachrichtenart eine Farbe** (`prv_kind_color`, Titel identisch in Stufe 1 + 2):
    SMS = Gelb, Signal = BlueMoon, Erinnerung = Cyan, Notiz/Liste = VividViolet,
    Anrufen? = VividCerulean (bewusst weg von Violett und von Grün/„Klingelt").
  - Aufnahme war Rot → **Magenta** (Rot jetzt für Fehler frei).
  - Titel-Textfarbe automatisch weiß auf dunklen Balken (`prv_dark_title`).
  - **Stufe 1 (Ziel)** zeigt nicht mehr „Ziel?", sondern die Art als Titel und darunter
    groß den Kurz-Inhalt: „An <Name>" / „In <Liste>" / „<Zeit>" (Dienst liefert den
    Kurz-Head via `askTarget`; keine „SMS an …"-Langform mehr).
  - **Erinnerungs-Confirm** ohne „Um:"-Präfix, nur die Zeit.
  - **Anruf-Confirm** (`prv_draw_call`): kein „An:"-Kopf mit Strich, sondern Name groß +
    Telefonnummer darunter.
- **Anruf-Tasten (2026-12-21):** Bei laufendem Anruf bleibt die Anzeige, beide Tasten gehen
  zurück zum Startbildschirm: **Select = auflegen** (`prv_hangup` → `comm_send_hangup`,
  danach „Aufgelegt" → Idle), **Back = verlassen ohne Auflegen** (`prv_leave_call` setzt
  nur `VoiceIdle` + `SbViewIdle`, der Anruf läuft auf dem Handy weiter). Die App bleibt dabei
  offen (kein `window_stack_pop` mehr, `voice_in_call()` entfällt). „Handy suchen" unverändert:
  Back stoppt das Klingeln, Select tut nichts. Hinweis in der „Klingelt"-Fußzeile.
  (Zuvor umgekehrt und per `window_stack_pop`; über langes Back ging es nicht, weil die
  Firmware kurzes Back bereits zum Auflegen nutzte.)
- **„Alarm"/„Wecker" (2026-12-17):** `ReminderParser.TRIGGER` erkennt zusätzlich
  „(neuer) Alarm" / „Wecker" / „set an alarm"; ohne eigenen Text wird der Erinnerungstext
  automatisch „Alarm" bzw. „Wecker" (z. B. „Neuer Alarm morgen um 8" → Erinnerung morgen
  08:00, Text „Alarm"). Tests in `LogicTest` grün.
- **Taschenlampe (2026-12-21):** Zwei neue Befehle „Taschenlampe/Licht an|aus"
  (DE/EN, auch „flashlight/torch on|off"). `CommandHandler.flashlight()` erkennt sie nur,
  wenn außer Licht- und An/Aus-Wörtern nichts weiter gesagt wird (wie „Handy suchen"), ohne
  Bestätigung. Ausführung im Dienst über `CameraManager.setTorchMode()` an der Rück-Kamera
  mit Blitz (keine CAMERA-Berechtigung nötig). Tests in `LogicTest` grün.
- **Offen (letzte Slice):** Service-Version bumpen, `MIN_SERVICE_VERSION` darauf setzen (altes
  Service → „neueren Service nötig"), Uhr-App-Version bumpen; dann Test auf echter Uhr/Handy
  (Emulator hängt). Die Wiederholbarkeit/Abläufe sind serviceseitig in `LogicTest` abgedeckt,
  der Uhr-Zustandsautomat selbst ist nur auf dem Gerät prüfbar.

## Offen / später
- Genaues Phasen-Protokoll Uhr↔PKJS festzurren (welche Keys, Reset bei „nochmal").
- `ReminderParser`-Toleranz für leeren Text im Ziel-Schritt.
- Entscheiden, ob `neue Liste X` zweistufig sinnvoll ist (hat keinen Inhalt über
  den Namen hinaus) — vermutlich einstufig lassen.
- Tests: Ziel-Parsing je Art, Ablauf inkl. „nochmal" in Schritt 1 und 2, Ablauf
  bei abgelaufenem `targetId`, altem Service.
