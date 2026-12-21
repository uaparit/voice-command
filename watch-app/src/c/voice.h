// Voice command on the watch (voice.c).

#pragma once
#include <pebble.h>
#include "view.h"

void voice_init(void);
void voice_deinit(void);

void voice_set_dictation(bool enabled);

void voice_set_two_step(bool enabled);

// Two-step step 1 result: the recognized target (kind + recipient / time / list)
void voice_on_target(SbMessageKind kind, const char *head);

void voice_select(void);

// true if something was discarded or left; otherwise the app asks whether to quit
bool voice_back(void);

typedef enum {
  SbCallNone = 0,
  SbCallStarted = 1,
  SbCallHangup = 2,
  SbRingStarted = 3,
  SbRingStopped = 4,
  SbCallGone = 5,
} SbCallAction;

void voice_on_result(const char *text, const char *reply, bool reply_failed, SbCallAction call);
void voice_on_error(const char *message);

// Aborts everything running (recording, dictation, waiting, preview, call view); the reminder has priority
void voice_abort(void);
// Notice from the phone, only when nothing is running (e.g. service outdated)
void voice_on_notice(const char *message);

void voice_on_confirm_request(SbMessageKind kind, const char *head, const char *text, const char *confirm_id);
