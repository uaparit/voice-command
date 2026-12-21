// Display of the watch app (view.c).

#pragma once
#include <pebble.h>

typedef enum {
  SbViewIdle,
  SbViewConnecting,
  SbViewListening,
  SbViewRecognizing,
  SbViewResult,
  SbViewError,
  SbViewNotice,
  SbViewConfirm,
  SbViewTarget,   // two-step: target shown big, awaiting the content
  SbViewSending,
  SbViewSent,
  SbViewCancelled,
  SbViewCall,
  SbViewHangingUp,
  SbViewCallEnded,
  SbViewRinging,
  SbViewStopping,
  SbViewRingStopped,
  SbViewReminder,      // ringing
  SbViewReminderDone,  // stopped, text stays
} SbViewState;

typedef enum {
  SbMessageSms,
  SbMessageSignal,
  SbMessageReminder,
  SbMessageNote,
  SbMessageList,
  SbMessageCall,  // only for an uncertain name
} SbMessageKind;

void view_init(Window *window);
void view_deinit(void);

void view_show(SbViewState state, const char *text);

void view_show_result(SbViewState state, const char *text, const char *reply, bool reply_failed);

void view_show_confirm(SbMessageKind kind, const char *head, const char *text);

// Two-step: show the recognized target (e.g. "Signal an Lisa") big for confirmation
void view_show_target(SbMessageKind kind, const char *head);

// For a confirm reached in two-step mode: Back repeats the step instead of discarding
void view_set_repeat_hint(bool repeat);

void view_scroll(int16_t delta);

SbViewState view_state(void);

void view_refresh(void);

void view_set_hints(bool hints);

void view_set_quit_asking(bool asking);
bool view_quit_asking(void);

// Whether Back asks "Quit?" before leaving; off: Back leaves at once
void view_set_ask_quit(bool ask);
bool view_ask_quit(void);
