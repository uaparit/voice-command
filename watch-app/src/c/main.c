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

static void prv_select(void) {
  if (view_quit_asking()) {
    window_stack_pop(true);
  } else if (!reminder_showing()) {
    reminder_cancel_close();  // the user keeps going: do not auto-close after a reminder
    voice_select();  // during a call and find my phone voice does nothing either
  }
}

static void prv_select_click(ClickRecognizerRef recognizer, void *context) {
  prv_select();
}

static void prv_back_click(ClickRecognizerRef recognizer, void *context) {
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

static void prv_drag(int16_t dy) {
  view_scroll(-dy);
}

static void prv_click_config_provider(void *context) {
  // No push-to-talk: the release arrives as soon as the microphone stream starts
  window_single_click_subscribe(BUTTON_ID_SELECT, prv_select_click);
  window_single_click_subscribe(BUTTON_ID_BACK, prv_back_click);
  window_single_repeating_click_subscribe(BUTTON_ID_UP, SCROLL_REPEAT_MS, prv_up_click);
  window_single_repeating_click_subscribe(BUTTON_ID_DOWN, SCROLL_REPEAT_MS, prv_down_click);
}

static void prv_window_load(Window *window) {
  view_init(window);
  voice_init();
  doubletap_init(prv_select, prv_drag);
  reminder_init();
}

static void prv_window_unload(Window *window) {
  reminder_deinit();
  doubletap_deinit();
  voice_deinit();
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
