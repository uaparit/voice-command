// Touch: double tap acts like Select, dragging scrolls the preview.
// Persist budget: one bool (touch on/off).

#include "doubletap.h"

#define TAP_MAX_MOVE        20
#define TAP_MAX_MS         300
#define DOUBLE_TAP_GAP_MS  400
#define DOUBLE_TAP_MAX_DIST 40
#define PERSIST_KEY_TOUCH 4

static SbDoubleTapHandler s_handler;
static SbDragHandler s_drag;
static bool s_enabled = true;
static bool s_subscribed;
static int16_t s_last_y;
static int16_t s_start_x, s_start_y;
static int32_t s_down_ms;
static bool s_moved;
static bool s_tap_pending;
static int32_t s_tap_up_ms;
static int16_t s_tap_x, s_tap_y;

static int32_t prv_now_ms(void) {
  time_t sec;
  uint16_t ms;
  time_ms(&sec, &ms);
  return (int32_t)sec * 1000 + ms;
}

static int16_t prv_abs(int16_t v) {
  return (v < 0) ? -v : v;
}

static void prv_tap(int32_t now) {
  bool near = prv_abs(s_start_x - s_tap_x) <= DOUBLE_TAP_MAX_DIST &&
              prv_abs(s_start_y - s_tap_y) <= DOUBLE_TAP_MAX_DIST;
  if (s_tap_pending && s_down_ms - s_tap_up_ms <= DOUBLE_TAP_GAP_MS && near) {
    s_tap_pending = false;
    s_handler();
    return;
  }
  s_tap_pending = true;
  s_tap_up_ms = now;
  s_tap_x = s_start_x;
  s_tap_y = s_start_y;
}

static void prv_touch_handler(const TouchEvent *event, void *context) {
  switch (event->type) {
    case TouchEvent_Touchdown:
      s_start_x = event->x;
      s_start_y = event->y;
      s_last_y = event->y;
      s_down_ms = prv_now_ms();
      s_moved = false;
      break;
    case TouchEvent_PositionUpdate:
      if (prv_abs(event->x - s_start_x) > TAP_MAX_MOVE || prv_abs(event->y - s_start_y) > TAP_MAX_MOVE) {
        s_moved = true;
      }
      s_drag(event->y - s_last_y);
      s_last_y = event->y;
      break;
    case TouchEvent_Liftoff: {
      int32_t now = prv_now_ms();
      if (!s_moved && now - s_down_ms <= TAP_MAX_MS) {
        prv_tap(now);
      } else {
        s_tap_pending = false;
      }
      break;
    }
  }
}

static void prv_subscribe(bool on) {
  if (on == s_subscribed) {
    return;
  }
  s_subscribed = on;
  s_tap_pending = false;
  if (on) {
    touch_service_subscribe(prv_touch_handler, NULL);
  } else {
    touch_service_unsubscribe();
  }
}

void doubletap_init(SbDoubleTapHandler handler, SbDragHandler drag) {
  s_handler = handler;
  s_drag = drag;
  s_enabled = !persist_exists(PERSIST_KEY_TOUCH) || persist_read_bool(PERSIST_KEY_TOUCH);
  prv_subscribe(s_enabled);
}

void doubletap_deinit(void) {
  prv_subscribe(false);
  s_handler = NULL;
}

void doubletap_set_enabled(bool enabled) {
  if (enabled != s_enabled) {
    s_enabled = enabled;
    persist_write_bool(PERSIST_KEY_TOUCH, enabled);
  }
  if (s_handler) {
    prv_subscribe(enabled);
  }
}

bool doubletap_enabled(void) {
  return s_enabled && touch_service_is_enabled();
}
