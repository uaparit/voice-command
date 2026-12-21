// Entry point of the watch app: one window; buttons and touch are dispatched to reminder,
// voice (voice.c) and display (view.c).

#include <pebble.h>
#include "comm.h"
#include "doubletap.h"
#include "lang.h"
#include "reminder.h"
#include "sound.h"
#include "view.h"
#include "voice.h"

#define SCROLL_STEP 26
#define SCROLL_REPEAT_MS 150

static Window *s_window;

#ifdef SB_SHOTS
// Screenshot build (SB_SHOTS=1 pebble build): fixed demo views, Select next / Back previous.
// Used by docs/capture_shots.sh to grab real emulator screenshots; not in release builds.
#define SB_SHOT_COUNT 8
static int s_shot;

static void prv_shot(int i) {
  switch (i) {
    case 0: view_show(SbViewIdle, NULL); break;
    case 1: view_show(SbViewListening, NULL); break;
    case 2: view_show_confirm(SbMessageSms, "Lisa", "I'm running late, start without me"); break;
    case 3: view_show_result(SbViewSent, "SMS", "SMS to Lisa sent", false); break;
    case 4: view_show(SbViewReminder, "Take out the trash"); break;
    case 5: view_show(SbViewCall, "Mom"); break;
    case 6: view_show(SbViewRinging, "Phone is ringing"); break;
    case 7: view_show_confirm(SbMessageNote, "Notes", "Buy milk and coffee"); break;
  }
}
#endif

static void prv_select(void) {
#ifdef SB_SHOTS
  s_shot = (s_shot + 1) % SB_SHOT_COUNT;
  prv_shot(s_shot);
  return;
#endif
  if (view_quit_asking()) {
    window_stack_pop(true);
  } else if (!reminder_showing()) {
    reminder_cancel_close();  // the user keeps going: do not auto-close after a reminder
    voice_select();  // call: hangs up; find my phone / idle: starts or does nothing
  }
}

static void prv_select_click(ClickRecognizerRef recognizer, void *context) {
  prv_select();
}

static void prv_back_click(ClickRecognizerRef recognizer, void *context) {
#ifdef SB_SHOTS
  s_shot = (s_shot + SB_SHOT_COUNT - 1) % SB_SHOT_COUNT;
  prv_shot(s_shot);
  return;
#endif
  if (view_quit_asking()) {
    view_set_quit_asking(false);
  } else if (!reminder_back() && !voice_back()) {
    if (view_ask_quit()) {
      view_set_quit_asking(true);
    } else {
      window_stack_pop(true);  // leave at once without asking
    }
  }
}

static void prv_up_click(ClickRecognizerRef recognizer, void *context) {
  view_scroll(-SCROLL_STEP);
}

static void prv_down_click(ClickRecognizerRef recognizer, void *context) {
  view_scroll(SCROLL_STEP);
}

#ifndef SB_SHOTS
static void prv_drag(int16_t dy) {
  view_scroll(-dy);
}
#endif

static void prv_click_config_provider(void *context) {
  // No push-to-talk: the release arrives as soon as the microphone stream starts
  window_single_click_subscribe(BUTTON_ID_SELECT, prv_select_click);
  window_single_click_subscribe(BUTTON_ID_BACK, prv_back_click);
  window_single_repeating_click_subscribe(BUTTON_ID_UP, SCROLL_REPEAT_MS, prv_up_click);
  window_single_repeating_click_subscribe(BUTTON_ID_DOWN, SCROLL_REPEAT_MS, prv_down_click);
}

static void prv_window_load(Window *window) {
  view_init(window);
#ifdef SB_SHOTS
  prv_shot(0);
#else
  voice_init();
  doubletap_init(prv_select, prv_drag);
  reminder_init();
#endif
}

static void prv_window_unload(Window *window) {
#ifndef SB_SHOTS
  reminder_deinit();
  doubletap_deinit();
  voice_deinit();
#endif
  view_deinit();
}

static void prv_init(void) {
  lang_init();
  sound_init();
  comm_init();
  s_window = window_create();
  window_set_background_color(s_window, GColorBlack);
  window_set_click_config_provider(s_window, prv_click_config_provider);
  window_set_window_handlers(s_window, (WindowHandlers){
    .load = prv_window_load,
    .unload = prv_window_unload,
  });
  window_stack_push(s_window, true);
}

static void prv_deinit(void) {
  window_destroy(s_window);
  comm_deinit();
  sound_deinit();
}

int main(void) {
  prv_init();
  app_event_loop();
  prv_deinit();
}
