#!/bin/bash
# Tests the Android-free parts (commands, reminders, HTTP server) on the PC.
set -e
cd "$(dirname "$0")"
OUT=$(mktemp -d)
javac -d "$OUT" src/de/uaparit/voicecommand/CommandHandler.java \
  src/de/uaparit/voicecommand/LocalHttpServer.java \
  src/de/uaparit/voicecommand/RequestAuth.java \
  src/de/uaparit/voicecommand/CommandProcessor.java \
  src/de/uaparit/voicecommand/ReminderParser.java \
  src/de/uaparit/voicecommand/Contacts.java src/de/uaparit/voicecommand/NoteBook.java \
  src/de/uaparit/voicecommand/I18n.java src/de/uaparit/voicecommand/SetupCheck.java \
  src/de/uaparit/voicecommand/RequestOptions.java \
  test/de/uaparit/voicecommand/LogicTest.java \
  test/de/uaparit/voicecommand/DevServer.java
java -cp "$OUT" de.uaparit.voicecommand.LogicTest
